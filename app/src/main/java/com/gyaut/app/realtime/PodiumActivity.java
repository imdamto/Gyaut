package com.gyaut.app.realtime;

import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.widget.Toast;
import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;   // ← 추가
import android.content.Intent;
import com.google.firebase.firestore.FirebaseFirestore;
import com.gyaut.app.common.FirestorePaths;
import com.gyaut.app.common.IntentKeys;
import com.gyaut.app.common.WindowInsetsHelper;
import com.gyaut.app.databinding.ActivityPodiumBinding;
import com.google.firebase.Timestamp;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.FieldValue;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import android.util.Log;
import androidx.appcompat.app.AlertDialog;
import com.google.firebase.firestore.DocumentReference;
import com.gyaut.app.question.AnswerWriteActivity;
import com.gyaut.app.question.Question;

import java.util.ArrayList;
import java.util.List;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class PodiumActivity extends AppCompatActivity {

    private ActivityPodiumBinding binding;
    private FirebaseFirestore db;
    private Handler handler = new Handler(Looper.getMainLooper());
    private ListenerRegistration confusionListener;
    // 학생들이 누른 시간 모아두기
    private List<Long> pressedTimes = new ArrayList<>();
    // 이 과목 전체 학생 수 (비율 계산용)
    private long studentCount = 0;
    // 교탁모드 질문 목록
    private List<PodiumQuestion> questionList = new ArrayList<>();
    private PodiumQuestionAdapter adapter;
    private ListenerRegistration questionListener;
    // 시계가 바뀌었는지 확인용 (분 바뀌면 "몇분 전" 다시 계산)
    private String lastClock = "";

    // 어느 과목, 어느 수업인지 (과목 상세 화면에서 받아옴)
    private String courseId;
    private String sessionId;

    // 갸웃 비율이 이만큼 넘으면 진동 (%)
    private static final int ALERT_PERCENT = 30;
    // 이미 진동 울렸는지 (기준 아래로 내려가면 다시 false)
    private boolean alerted = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        binding = ActivityPodiumBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        WindowInsetsHelper.applyTo(binding.getRoot());

        db = FirebaseFirestore.getInstance();

        // 앞 화면(과목 상세, 수업 시작)에서 넘겨준 과목, 수업 아이디 받기
        courseId = getIntent().getStringExtra(IntentKeys.COURSE_ID);
        sessionId = getIntent().getStringExtra(IntentKeys.SESSION_ID);

        // 아이디가 없으면 어느 수업인지 몰라서 화면 닫기
        if (courseId == null || sessionId == null) {
            Toast.makeText(this, "수업 정보를 찾을 수 없어요", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        loadClassInfo();

        // 질문 목록 준비
        adapter = new PodiumQuestionAdapter(
                questionList,
                question -> markAnswered(question),

                // 더보기 메뉴에서 선택한 기능을 교탁 화면의 처리 메서드와 연결
                new PodiumQuestionAdapter.OnQuestionActionListener() {

                    @Override
                    // 질문의 공개 상태 전환
                    public void onHideClick(PodiumQuestion question) {
                        toggleQuestionStatus(question);
                    }

                    @Override
                    // 경고 부여 전 확인창 표시
                    public void onWarningClick(PodiumQuestion question) {
                        showWarningConfirmDialog(question);
                    }

                    @Override
                    // 삭제 전 확인창 표시
                    public void onDeleteClick(PodiumQuestion question) {
                        showDeleteDialog(question);
                    }

                    @Override
                    // 선택한 질문의 답변 작성 화면으로 이동
                    public void onAnswerClick(PodiumQuestion question) {
                        Intent intent = new Intent(
                                PodiumActivity.this,
                                AnswerWriteActivity.class);

                        // 답변 작성에 필요한 과목 ID와 질문 ID 전달
                        intent.putExtra("courseId", courseId);
                        intent.putExtra("questionId", question.id);

                        startActivity(intent);
                    }
                }
        );
        binding.rvQuestions.setLayoutManager(new LinearLayoutManager(this));
        binding.rvQuestions.setAdapter(adapter);

        // 왼쪽 위 뒤로가기 (수업은 계속 진행 중, 교탁 화면만 닫힘)
        binding.btnBack.setOnClickListener(v -> finish());

        // 수업 종료
        binding.btnEndClass.setOnClickListener(v -> confirmEndClass());

    }
    // 질문 작성자에게 경고 부여
    private void giveWarning(PodiumQuestion question) {
        // 질문 작성자의 UID로 경고 대상 확인
        String studentUid = question.authorUid;
        if (studentUid == null || studentUid.isEmpty()) {
            Toast.makeText(this, "학생 정보를 찾을 수 없습니다.",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        // 해당 과목의 수강생 문서와 질문 문서 참조
        DocumentReference userRef = db.collection("courses")
                .document(courseId)
                .collection("members")
                .document(studentUid);
        DocumentReference questionRef = db.collection("courses")
                .document(courseId)
                .collection("questions")
                .document(question.id);
        // 경고 횟수와 질문의 경고 여부를 하나의 트랜잭션으로 저장
        db.runTransaction(transaction -> {

            DocumentSnapshot snapshot = transaction.get(userRef);
            DocumentSnapshot questionSnapshot = transaction.get(questionRef);

            // 학생 또는 질문 문서가 없으면 경고 처리 중단
            if (!snapshot.exists() || !questionSnapshot.exists()) {
                throw new IllegalStateException("학생 또는 질문 정보가 없습니다.");
            }

            // 서버에 저장된 경고 여부를 확인하여 동일 질문의 중복 경고 방지
            if (Boolean.TRUE.equals(questionSnapshot.getBoolean("warned"))) {
                throw new IllegalStateException("이미 경고한 질문입니다.");
            }

            // 기존 경고 횟수를 읽고 최대 2회까지만 누적
            Long count = snapshot.getLong("warningCount");

            long currentCount = count != null ? count : 0;
            long newCount = Math.min(currentCount + 1, 2);

            // 학생의 경고 횟수와 해당 질문의 경고 완료 상태를 함께 갱신
            transaction.update(userRef, "warningCount", newCount);
            transaction.update(questionRef, "warned", true);

            return newCount;
        }).addOnSuccessListener(count -> {
            Toast.makeText(this,
                    "경고 " + count + "회 부여 완료",
                    Toast.LENGTH_SHORT).show();

        }).addOnFailureListener(e -> {

            Toast.makeText(this,
                    "경고 처리 실패: " + e.getMessage(),
                    Toast.LENGTH_SHORT).show();

        });
    }
    // 질문 삭제 여부를 교수에게 확인
    private void showDeleteDialog(PodiumQuestion question){

        new AlertDialog.Builder(this)
                .setTitle("질문 삭제")
                .setMessage("해당 질문을 삭제하시겠습니까?\n\n"
                        + question.content)

                .setNegativeButton("취소", (dialog, which) -> {
                    dialog.dismiss();
                })

                .setPositiveButton("삭제", (dialog, which) -> {
                    deleteQuestion(question.id);
                })

                .show();
    }
    // 선택한 질문 문서를 Firestore에서 삭제
    private void deleteQuestion(String questionId) {

        db.collection("courses")
                .document(courseId)
                .collection("questions")
                .document(questionId)
                .delete()

                .addOnSuccessListener(unused -> {

                    Toast.makeText(this,
                            "질문이 삭제되었습니다.",
                            Toast.LENGTH_SHORT).show();
                })

                .addOnFailureListener(e -> {

                    Toast.makeText(this,
                            "질문 삭제 실패",
                            Toast.LENGTH_SHORT).show();

                    Log.e("FirebaseTest", "삭제 실패", e);
                });
    }
    // 현재 공개 상태에 따라 숨김 또는 공개로 전환
    private void toggleQuestionStatus(PodiumQuestion question) {
        String newStatus = "visible".equals(question.status)
                ? "hidden" : "visible";

        db.collection("courses")
                .document(courseId)
                .collection("questions")
                .document(question.id)

                .update("status", newStatus).addOnSuccessListener(unused ->
                        Toast.makeText(this,
                                "hidden".equals(newStatus)
                                        ? "질문이 숨김 처리되었습니다."
                                        : "질문이 다시 공개되었습니다.",
                                Toast.LENGTH_SHORT).show())

                .addOnFailureListener(e -> {

                    Toast.makeText(this,
                            "상태 변경 실패",
                            Toast.LENGTH_SHORT).show();

                    Log.e("FirebaseTest", "상태 변경 실패", e);
                });
    }
    // 경고 대상 질문과 2회 누적 시 제한 내용을 안내하고 확인받기
    private void showWarningConfirmDialog(PodiumQuestion question) {

        new AlertDialog.Builder(this)
                .setTitle("경고 부여")
                .setMessage(
                        "해당 질문을 작성한 학생에게 경고를 부여하시겠습니까?\n\n"
                                + question.content
                                + "\n\n경고가 2회 누적되면 질문 작성이 제한됩니다.")
                .setNegativeButton("취소", null)
                .setPositiveButton("경고",
                        (dialog, which) -> giveWarning(question))
                .show();
    }
    // 과목명, 주차 불러오기
    private void loadClassInfo() {
        db.collection(FirestorePaths.COURSES).document(courseId).get()
                .addOnSuccessListener(course -> {
                    binding.tvCourseName.setText(course.getString("name"));
                    Long count = course.getLong("studentCount");
                    if (count != null) {
                        studentCount = count;
                    }
                    updateRatio();
                })
                .addOnFailureListener(e ->
                        Toast.makeText(this, "수업 정보를 못 불러왔어요", Toast.LENGTH_SHORT).show());

        db.collection(FirestorePaths.COURSES).document(courseId)
                .collection(FirestorePaths.SESSIONS).document(sessionId).get()
                .addOnSuccessListener(session -> {
                    Long week = session.getLong("week");
                    binding.tvLiveWeek.setText("LIVE · " + week + "주차");
                });
    }

    // confusion 컬렉션 실시간으로 받기
    private void listenConfusion() {
        confusionListener = db.collection(FirestorePaths.COURSES).document(courseId)
                .collection(FirestorePaths.SESSIONS).document(sessionId)
                .collection(FirestorePaths.CONFUSION)
                .addSnapshotListener((value, error) -> {
                    if (error != null || value == null) {
                        return;
                    }

                    pressedTimes.clear();
                    for (DocumentSnapshot doc : value.getDocuments()) {
                        Timestamp pressedAt = doc.getTimestamp("pressedAt",
                                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE);
                        if (pressedAt != null) {
                            pressedTimes.add(pressedAt.toDate().getTime());
                        }
                    }
                    updateRatio();
                });
    }

    // 이 수업 질문 실시간으로 받기
    private void listenQuestions() {
        questionListener = db.collection(FirestorePaths.COURSES).document(courseId)
                .collection(FirestorePaths.QUESTIONS)
                .whereEqualTo("sessionId", sessionId)
                .addSnapshotListener((value, error) -> {
                    if (error != null || value == null) {
                        return;
                    }
                    questionList.clear();
                    // 숨김 질문도 교수 화면에 포함하여 다시 공개할 수 있도록 함
                    for (DocumentSnapshot doc : value.getDocuments()) {
                        PodiumQuestion q = new PodiumQuestion();
                        q.id = doc.getId();
                        q.content = doc.getString("content");
                        // 질문 관리에 필요한 작성자 UID, 공개 상태, 경고 여부 조회
                        q.authorUid = doc.getString("authorUid");
                        q.status = doc.getString("status");
                        q.warned = Boolean.TRUE.equals(doc.getBoolean("warned"));
                        Long likes = doc.getLong("likeCount");
                        q.likeCount = likes != null ? likes : 0;

                        Timestamp createdAt = doc.getTimestamp("createdAt",
                                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE);
                        q.createdAt = createdAt != null ? createdAt.toDate().getTime() : System.currentTimeMillis();

                        Boolean answered = doc.getBoolean("answered");
                        q.answered = answered != null && answered;

                        questionList.add(q);
                    }

                    // 정렬: 숨긴 질문은 맨 밑 -> 답변 안 한 것 먼저 -> 궁금해요 많은 순 -> 먼저 올라온 순
                    questionList.sort((a, b) -> {
                        boolean aHidden = "hidden".equals(a.status);
                        boolean bHidden = "hidden".equals(b.status);
                        if (aHidden != bHidden) {
                            return aHidden ? 1 : -1;
                        }
                        if (a.answered != b.answered) {
                            return a.answered ? 1 : -1;
                        }
                        if (a.likeCount != b.likeCount) {
                            return Long.compare(b.likeCount, a.likeCount);
                        }
                        return Long.compare(a.createdAt, b.createdAt);
                    });

                    // 숨긴 질문은 개수에서 빼기
                    int visibleCount = 0;
                    for (PodiumQuestion q : questionList) {
                        if (!"hidden".equals(q.status)) {
                            visibleCount++;
                        }
                    }
                    binding.tvQuestionCount.setText(visibleCount + "개");
                    adapter.notifyDataSetChanged();
                });
    }

    // 답변 완료 저장 -> 리스너가 다시 받아서 맨 밑으로 정렬됨
    private void markAnswered(PodiumQuestion question) {
        db.collection(FirestorePaths.COURSES).document(courseId)
                .collection(FirestorePaths.QUESTIONS).document(question.id)
                .update("answered", true, "answeredAt", FieldValue.serverTimestamp())
                .addOnFailureListener(e ->
                        Toast.makeText(this, "저장 실패: " + e.getMessage(), Toast.LENGTH_SHORT).show());
    }

    // 수업 종료 확인창
    private void confirmEndClass() {
        new MaterialAlertDialogBuilder(this)
                .setMessage("수업을 종료할까요?")
                .setPositiveButton("종료", (dialog, which) -> endClass())
                .setNegativeButton("취소", null)
                .show();
    }

    // 과목 문서에서 진행 중인 수업 ID 지우기 -> 학생 화면도 자동으로 닫힘
    private void endClass() {
        db.collection(FirestorePaths.COURSES).document(courseId)
                .update("liveSessionId", FieldValue.delete())
                .addOnSuccessListener(unused -> {
                    Toast.makeText(this, "수업을 종료했어요", Toast.LENGTH_SHORT).show();
                    finish();
                })
                .addOnFailureListener(e ->
                        Toast.makeText(this, "수업을 종료하지 못했어요. 다시 시도해 주세요", Toast.LENGTH_LONG).show());
    }

    // 3분 안에 누른 사람 세서 %, 몇명 중 몇명, 막대 바꾸기
    private void updateRatio() {
        long now = System.currentTimeMillis();
        int count = 0;
        for (long time : pressedTimes) {
            if (now - time < FirestorePaths.CONFUSION_WINDOW_MS) {
                count++;
            }
        }

        int percent = 0;
        if (studentCount > 0) {
            percent = (int) (count * 100 / studentCount);
        }

        binding.tvPercent.setText(percent + "%");
        binding.tvTotal.setText(studentCount + "명 중");
        binding.tvConfusedCount.setText(count + "명");
        binding.barPercent.setProgress(percent);

        // 기준 넘는 순간 한 번만 진동
        if (percent >= ALERT_PERCENT && !alerted) {
            alerted = true;
            vibrate();
        } else if (percent < ALERT_PERCENT) {
            // 다시 내려가면 다음에 또 울릴 수 있게
            alerted = false;
        }
    }

    // 폰 진동 0.5초
    private void vibrate() {
        Vibrator vibrator = (Vibrator) getSystemService(VIBRATOR_SERVICE);
        // 진동 없는 기기면 그냥 넘어가기
        if (vibrator == null || !vibrator.hasVibrator()) {
            return;
        }
        vibrator.vibrate(VibrationEffect.createOneShot(500, VibrationEffect.DEFAULT_AMPLITUDE));
    }

    @Override
    protected void onStart() {
        super.onStart();
        listenConfusion();
        listenQuestions();
        handler.post(clock);
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (confusionListener != null) {
            confusionListener.remove();
            confusionListener = null;
        }
        if (questionListener != null) {
            questionListener.remove();
            questionListener = null;
        }
        handler.removeCallbacks(clock);
    }

    // 시계 + 비율 다시 세기. 1초마다
    private final Runnable clock = new Runnable() {
        @Override
        public void run() {
            String now = new SimpleDateFormat("HH:mm", Locale.KOREA).format(new Date());
            binding.tvClock.setText(now);
            updateRatio(); // 3분 지난 사람 빠지게 같이 다시 세기
            // 분이 바뀌면 "몇분 전"도 다시 계산하게 목록 새로 그리기
            if (!now.equals(lastClock)) {
                lastClock = now;
                adapter.notifyDataSetChanged();
            }
            handler.postDelayed(this, 1000);
        }
    };
}