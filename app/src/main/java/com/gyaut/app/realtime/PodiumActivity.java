package com.gyaut.app.realtime;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import com.gyaut.app.R;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.util.Log;
import android.widget.Toast;
import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import com.google.firebase.firestore.FirebaseFirestore;
import com.gyaut.app.common.FirestorePaths;
import com.gyaut.app.common.QuestionStatus;
import com.gyaut.app.common.IntentKeys;
import com.gyaut.app.common.WindowInsetsHelper;
import com.gyaut.app.databinding.ActivityPodiumBinding;
import com.google.firebase.Timestamp;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.FieldValue;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.firebase.firestore.DocumentReference;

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
    private List<Long> pressedTimes = new ArrayList<>();
    private int lastCount = -1;
    // 비율 계산용 전체 학생 수
    private long studentCount = 0;
    private List<PodiumQuestion> questionList = new ArrayList<>();
    private PodiumQuestionAdapter adapter;
    private ListenerRegistration questionListener;
    // 분이 바뀌면 "몇 분 전"을 다시 그리려고 기억
    private String lastClock = "";

    private String courseId;
    private String sessionId;

    // 갸웃 비율이 이 % 이상이 되면 진동
    private static final int ALERT_PERCENT = 30;
    private boolean alerted = false;
    private SharedPreferences prefs;
    private boolean vibrateOn;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        binding = ActivityPodiumBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        WindowInsetsHelper.applyTo(binding.getRoot());

        db = FirebaseFirestore.getInstance();

        courseId = getIntent().getStringExtra(IntentKeys.COURSE_ID);
        sessionId = getIntent().getStringExtra(IntentKeys.SESSION_ID);

        if (courseId == null || sessionId == null) {
            Toast.makeText(this, "수업 정보를 찾을 수 없어요", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        loadClassInfo();

        adapter = new PodiumQuestionAdapter(
                questionList,
                question -> markAnswered(question),
                new PodiumQuestionAdapter.OnQuestionActionListener() {
                    @Override
                    public void onHideClick(PodiumQuestion question) {
                        toggleQuestionStatus(question);
                    }

                    @Override
                    public void onWarningClick(PodiumQuestion question) {
                        showWarningConfirmDialog(question);
                    }

                    @Override
                    public void onDeleteClick(PodiumQuestion question) {
                        showDeleteDialog(question);
                    }
                }
        );
        binding.rvQuestions.setLayoutManager(new LinearLayoutManager(this));
        binding.rvQuestions.setAdapter(adapter);

        // 뒤로 가기는 교탁 화면만 닫음 (수업은 계속)
        binding.btnBack.setOnClickListener(v -> finish());

        binding.btnEndClass.setOnClickListener(v -> confirmEndClass());

        prefs = getSharedPreferences("podium", MODE_PRIVATE);
        vibrateOn = prefs.getBoolean("vibrateOn", true);
        showVibrateButton();
        binding.btnVibrate.setOnClickListener(v -> toggleVibrate());
    }


    // 질문 작성자에게 경고 (질문 하나에 한 번, 최대 2회)
    private void giveWarning(PodiumQuestion question) {
        if (question.authorUid == null) {
            Toast.makeText(this, "작성자 정보가 없어요", Toast.LENGTH_SHORT).show();
            return;
        }
        DocumentReference courseRef = db.collection(FirestorePaths.COURSES).document(courseId);
        DocumentReference memberRef = courseRef.collection(FirestorePaths.MEMBERS).document(question.authorUid);
        DocumentReference questionRef = courseRef.collection(FirestorePaths.QUESTIONS).document(question.id);

        db.runTransaction(transaction -> {
            DocumentSnapshot member = transaction.get(memberRef);
            DocumentSnapshot target = transaction.get(questionRef);
            if (!member.exists() || !target.exists()) {
                throw new IllegalStateException("학생이나 질문을 찾을 수 없어요");
            }
            if (Boolean.TRUE.equals(target.getBoolean("warned"))) {
                throw new IllegalStateException("이미 경고한 질문이에요");
            }
            Long count = member.getLong("warningCount");
            long newCount = Math.min((count != null ? count : 0) + 1, 2);
            transaction.update(memberRef, "warningCount", newCount);
            transaction.update(questionRef, "warned", true);
            return newCount;
        }).addOnSuccessListener(count -> {
            Log.d("Gyaut", "경고 " + count + "회");
            Toast.makeText(this, "경고 " + count + "회", Toast.LENGTH_SHORT).show();
        }).addOnFailureListener(e ->
                Toast.makeText(this, e instanceof IllegalStateException
                        ? e.getMessage() : "경고하지 못했어요", Toast.LENGTH_SHORT).show());
    }

    private void showDeleteDialog(PodiumQuestion question) {
        new MaterialAlertDialogBuilder(this)
                .setTitle("질문을 삭제할까요?")
                .setMessage(question.content)
                .setPositiveButton("삭제", (dialog, which) -> deleteQuestion(question.id))
                .setNegativeButton("취소", null)
                .show();
    }

    private void deleteQuestion(String questionId) {
        db.collection(FirestorePaths.COURSES).document(courseId)
                .collection(FirestorePaths.QUESTIONS).document(questionId)
                .delete()
                .addOnSuccessListener(unused ->
                        Toast.makeText(this, "질문을 삭제했어요", Toast.LENGTH_SHORT).show())
                .addOnFailureListener(e ->
                        Toast.makeText(this, "질문을 삭제하지 못했어요", Toast.LENGTH_SHORT).show());
    }

    // 숨김, 공개 바꾸기
    private void toggleQuestionStatus(PodiumQuestion question) {
        boolean hide = QuestionStatus.VISIBLE.equals(question.status);
        db.collection(FirestorePaths.COURSES).document(courseId)
                .collection(FirestorePaths.QUESTIONS).document(question.id)
                .update("status", hide ? QuestionStatus.HIDDEN : QuestionStatus.VISIBLE)
                .addOnSuccessListener(unused -> Toast.makeText(this,
                        hide ? "질문을 숨겼어요" : "질문을 다시 공개했어요", Toast.LENGTH_SHORT).show())
                .addOnFailureListener(e ->
                        Toast.makeText(this, "바꾸지 못했어요", Toast.LENGTH_SHORT).show());
    }

    private void showWarningConfirmDialog(PodiumQuestion question) {
        new MaterialAlertDialogBuilder(this)
                .setTitle("작성자에게 경고할까요?")
                .setMessage(question.content + "\n\n경고 2회면 이 과목에서 질문을 쓸 수 없어요.")
                .setPositiveButton("경고", (dialog, which) -> giveWarning(question))
                .setNegativeButton("취소", null)
                .show();
    }
    // 과목명, 학생 수, 주차 불러오기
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
                        Toast.makeText(this, "수업 정보를 불러오지 못했어요", Toast.LENGTH_SHORT).show());

        db.collection(FirestorePaths.COURSES).document(courseId)
                .collection(FirestorePaths.SESSIONS).document(sessionId).get()
                .addOnSuccessListener(session -> {
                    Long week = session.getLong("week");
                    binding.tvLiveWeek.setText("LIVE · " + week + "주차");
                });
    }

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

    // 이 수업 질문 (숨긴 질문도 다시 공개할 수 있게 포함)
    private void listenQuestions() {
        questionListener = db.collection(FirestorePaths.COURSES).document(courseId)
                .collection(FirestorePaths.QUESTIONS)
                .whereEqualTo("sessionId", sessionId)
                .addSnapshotListener((value, error) -> {
                    if (error != null || value == null) {
                        return;
                    }
                    questionList.clear();
                    for (DocumentSnapshot doc : value.getDocuments()) {
                        PodiumQuestion q = new PodiumQuestion();
                        q.id = doc.getId();
                        q.content = doc.getString("content");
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

                    // 숨긴 질문은 맨 아래, 답변 안 한 질문 먼저, 그다음 궁금해요 많은 순, 먼저 올라온 순
                    questionList.sort((a, b) -> {
                        boolean aHidden = QuestionStatus.HIDDEN.equals(a.status);
                        boolean bHidden = QuestionStatus.HIDDEN.equals(b.status);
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

                    int visibleCount = 0;
                    for (PodiumQuestion q : questionList) {
                        if (!QuestionStatus.HIDDEN.equals(q.status)) {
                            visibleCount++;
                        }
                    }
                    binding.tvQuestionCount.setText(visibleCount + "개");
                    adapter.notifyDataSetChanged();
                });
    }

    // 답변 완료 저장. 목록에서는 아래로 내려감
    private void markAnswered(PodiumQuestion question) {
        db.collection(FirestorePaths.COURSES).document(courseId)
                .collection(FirestorePaths.QUESTIONS).document(question.id)
                .update("answered", true)
                .addOnSuccessListener(unused -> Log.d("Gyaut", "답변 완료: " + question.content))
                .addOnFailureListener(e ->
                        Toast.makeText(this, "저장하지 못했어요", Toast.LENGTH_SHORT).show());
    }

    private void confirmEndClass() {
        new MaterialAlertDialogBuilder(this)
                .setMessage("수업을 종료할까요?")
                .setPositiveButton("종료", (dialog, which) -> endClass())
                .setNegativeButton("취소", null)
                .show();
    }

    // liveSessionId를 지우면 학생 수업 화면도 닫힘
    private void endClass() {
        db.collection(FirestorePaths.COURSES).document(courseId)
                .update("liveSessionId", FieldValue.delete())
                .addOnSuccessListener(unused -> {
                    Log.d("Gyaut", "수업 종료");
                    Toast.makeText(this, "수업을 종료했어요", Toast.LENGTH_SHORT).show();
                    finish();
                })
                .addOnFailureListener(e ->
                        Toast.makeText(this, "수업을 종료하지 못했어요. 다시 시도해 주세요", Toast.LENGTH_LONG).show());
    }

    // 3분 안에 누른 사람 비율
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

        if (count != lastCount) {
            lastCount = count;
            Log.d("Gyaut", "갸웃 " + count + "명 / " + studentCount + "명 (" + percent + "%)");
        }

        // 기준을 넘는 순간 한 번만 울리고, 내려가면 다시 울릴 수 있게
        if (percent >= ALERT_PERCENT && !alerted) {
            alerted = true;
            Log.d("Gyaut", "갸웃 " + ALERT_PERCENT + "% 넘음, 진동");
            vibrate();
        } else if (percent < ALERT_PERCENT) {
            alerted = false;
        }
    }

    private void vibrate() {
        if (!vibrateOn) {
            return;
        }
        Vibrator vibrator = (Vibrator) getSystemService(VIBRATOR_SERVICE);
        if (vibrator == null || !vibrator.hasVibrator()) {
            return;
        }
        vibrator.vibrate(VibrationEffect.createOneShot(500, VibrationEffect.DEFAULT_AMPLITUDE));
    }

    private void toggleVibrate() {
        vibrateOn = !vibrateOn;
        SharedPreferences.Editor editor = prefs.edit();
        editor.putBoolean("vibrateOn", vibrateOn);
        editor.apply();
        showVibrateButton();
        Toast.makeText(this, vibrateOn ? "진동 알림을 켰어요" : "진동 알림을 껐어요", Toast.LENGTH_SHORT).show();
    }

    private void showVibrateButton() {
        int color = getColor(vibrateOn ? R.color.primary : R.color.text2);
        binding.btnVibrate.setText(vibrateOn ? "진동 ON" : "진동 OFF");
        binding.btnVibrate.setTextColor(color);
        binding.btnVibrate.setStrokeColor(ColorStateList.valueOf(color));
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

    // 1초마다 시계와 비율 갱신
    private final Runnable clock = new Runnable() {
        @Override
        public void run() {
            String now = new SimpleDateFormat("HH:mm", Locale.KOREA).format(new Date());
            binding.tvClock.setText(now);
            updateRatio();
            if (!now.equals(lastClock)) {
                lastClock = now;
                adapter.notifyDataSetChanged();
            }
            handler.postDelayed(this, 1000);
        }
    };
}