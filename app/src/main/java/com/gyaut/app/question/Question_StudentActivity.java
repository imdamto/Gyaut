package com.gyaut.app.question;

import android.app.AlertDialog;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.Toast;
import java.util.List;
import androidx.appcompat.app.AppCompatActivity;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.gyaut.app.R;
import com.gyaut.app.common.WindowInsetsHelper;
import java.util.HashMap;
import java.util.Map;
import androidx.recyclerview.widget.RecyclerView;
import androidx.recyclerview.widget.LinearLayoutManager;
import android.content.Intent;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.ListenerRegistration;
import java.util.ArrayList;
import com.google.firebase.firestore.Source;
import com.gyaut.app.common.IntentKeys;
import android.widget.Spinner;
import android.widget.ArrayAdapter;
import android.widget.AdapterView;
import android.view.View;
import java.util.Collections;
public class Question_StudentActivity extends AppCompatActivity {
    FirebaseFirestore db;
    RecyclerView recyclerQuestions;
    // 현재 과목 및 수업 정보
    String courseId;
    String sessionId;
    Long week;
    String topic = "";
    ArrayList<Question> questionList;
    QuestionAdapter adapter;
    ListenerRegistration listener;
    ListenerRegistration warningListener;
    // 0: 시간순, 1: 공감순
    private int sortType = 0;
    long lastWarningCount = 0;
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // 질문 입력 화면 연결
        setContentView(R.layout.activity_question);
// 상태 표시줄과 레이아웃이 겹치지 않도록 설정
        WindowInsetsHelper.applyTo(findViewById(R.id.main));
// 뒤로가기 버튼
        findViewById(R.id.btnBack).setOnClickListener(v -> finish());
        // 1. 화면의 입력창과 버튼 연결
        Button btnSubmit = findViewById(R.id.btnSubmit);
        // 2. Firebase 객체 생성
        FirebaseAuth auth = FirebaseAuth.getInstance();
        db = FirebaseFirestore.getInstance();
        // 앞 화면에서 전달한 실제 과목 ID와 수업 ID 사용
        courseId = getIntent().getStringExtra(IntentKeys.COURSE_ID);
        sessionId = getIntent().getStringExtra(IntentKeys.SESSION_ID);
        // 필수 수업 정보가 없으면 질문 화면 종료
        if (courseId == null || sessionId == null) {
            Toast.makeText(this, "수업 정보를 찾을 수 없습니다.",
                    Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        // 현재 수업의 주차와 주제 조회
        loadSessionInfo();
        // 로그인 전에는 버튼 비활성화
        btnSubmit.setEnabled(false);
// 3. 기존 로그인 정보 사용
        boolean isLoggedIn = auth.getCurrentUser() != null
                && !auth.getCurrentUser().isAnonymous();

        btnSubmit.setEnabled(isLoggedIn);

        if (isLoggedIn) {
            // 질문 등록 전에 서버의 경고 횟수 확인
            btnSubmit.setOnClickListener(v -> checkWarningBeforeSubmit());
        } else {
            Toast.makeText(this, "로그인이 필요합니다.",
                    Toast.LENGTH_SHORT).show();
        }
        recyclerQuestions = findViewById(R.id.recyclerQuestions);

        recyclerQuestions.setLayoutManager(
                new LinearLayoutManager(this));

        questionList = new ArrayList<>();
        adapter = new QuestionAdapter(
                questionList,
                new QuestionAdapter.OnQuestionClickListener() {
                    @Override
                    public void onLikeClick(Question question) {
                        toggleLike(question);
                    }
                    @Override
                    public void onAnswerClick(Question question) {

                        Intent intent = new Intent(
                                Question_StudentActivity.this,
                                AnswerViewActivity.class
                        );

                        intent.putExtra("courseId", courseId);
                        intent.putExtra("questionId", question.id);

                        startActivity(intent);
                    }
                },
                false
        );
        recyclerQuestions.setAdapter(adapter);

// 정렬 메뉴 연결
        Spinner spinnerSort = findViewById(R.id.spinnerSort);

        String[] sortOptions = {"시간순", "공감순"};

        ArrayAdapter<String> sortAdapter = new ArrayAdapter<>(
                this,
                android.R.layout.simple_spinner_item,
                sortOptions
        );

        sortAdapter.setDropDownViewResource(
                android.R.layout.simple_spinner_dropdown_item
        );

        spinnerSort.setAdapter(sortAdapter);

        spinnerSort.setOnItemSelectedListener(
                new AdapterView.OnItemSelectedListener() {

                    @Override
                    public void onItemSelected(
                            AdapterView<?> parent, View view,
                            int position, long id) {

                        sortType = position;
                        sortQuestions();
                    }

                    @Override
                    public void onNothingSelected(AdapterView<?> parent) {
                    }
                });

        loadQuestions();
        if (isLoggedIn) {
            // 수강생의 경고 횟수 변경을 실시간으로 감지
            listenWarningCount();
        }
    }
    // 현재 세션 문서에서 질문에 저장할 주차와 주제 불러오기
    private void loadSessionInfo() {

        db.collection("courses")
                .document(courseId)
                .collection("sessions")
                .document(sessionId)
                .get()
                .addOnSuccessListener(document -> {
                    if (document.exists()) {
                        week = document.getLong("week");
                        topic = document.getString("topic");

                        // 주제가 없는 수업은 빈 문자열로 처리
                        if (topic == null) {
                            topic = "";
                        }
                    }
                })
                .addOnFailureListener(e ->
                        Toast.makeText(this,
                                "수업 정보 조회 실패",
                                Toast.LENGTH_SHORT).show());
    }
    // 입력값 검증 후 현재 수업의 질문 등록
    private void submitQuestion() {
        // 수업 정보가 아직 확인되지 않았으면 등록 중단
        if (week == null) {
            Toast.makeText(this, "수업 정보를 확인할 수 없습니다.",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        EditText editQuestion = findViewById(R.id.editQuestion);

        FirebaseAuth auth = FirebaseAuth.getInstance();

        String content = editQuestion.getText()
                .toString().trim();
        // 공백을 제외한 질문 내용이 5글자 미만이면 등록 제한
        if (content.replaceAll("[\\s\\p{Z}]", "").length() < 5) {
            Toast.makeText(this,
                    "질문을 최소 5글자 이상 입력해 주세요.",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        if (auth.getCurrentUser() == null) {
            Toast.makeText(this, "로그인이 필요합니다.",
                    Toast.LENGTH_SHORT).show();
            return;
        }

        Map<String, Object> question = new HashMap<>();

        question.put("authorUid", auth.getCurrentUser().getUid());
        question.put("content", content);
        question.put("createdAt", FieldValue.serverTimestamp());
        question.put("likeCount", 0);
        // 질문을 현재 세션에 연결하고 공개 상태 및 수업 정보 저장
        question.put("sessionId", sessionId);
        question.put("status", "visible");
        question.put("topic", topic);
        question.put("week", week);

        db.collection("courses")
                .document(courseId)
                .collection("questions")
                .add(question)
                .addOnSuccessListener(documentReference -> {

                    Toast.makeText(this, "질문이 등록되었습니다.",
                            Toast.LENGTH_SHORT).show();

                    editQuestion.setText("");

                    Log.d("FirebaseTest",
                            "문서 ID: " + documentReference.getId());

                })
                .addOnFailureListener(e -> {

                    Toast.makeText(this, "질문 등록 실패",
                            Toast.LENGTH_SHORT).show();

                    Log.e("FirebaseTest", "질문 저장 실패", e);
                });
    }
    // 현재 수업의 공개 질문만 실시간으로 조회
    private void loadQuestions() {

        listener = db.collection("courses")
                .document(courseId)
                .collection("questions")
                .whereEqualTo("status", "visible")
                .whereEqualTo("sessionId", sessionId)
                .addSnapshotListener((value, error) -> {

                    if (error != null) {
                        Log.e("FirebaseTest",
                                "질문 조회 실패", error);
                        return;
                    }

                    if (value == null) {
                        return;
                    }

                    questionList.clear();

                    for (DocumentSnapshot document
                            : value.getDocuments()) {

                        Question question =
                                document.toObject(Question.class);

                        if (question != null) {

                            question.id = document.getId();

                            questionList.add(question);
                        }
                    }
                    sortQuestions();
                });
    }
    // 질문 공감 추가 또는 취소
    private void toggleLike(Question question) {

        String uid = FirebaseAuth.getInstance().getUid();

        if (uid == null) {
            Toast.makeText(this,
                    "로그인이 필요합니다.",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        // 본인이 작성한 질문에는 공감할 수 없도록 처리
        if (uid.equals(question.authorUid)) {
            Toast.makeText(this,
                    "자신의 질문에는 공감할 수 없습니다.",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        // 공감할 질문의 Firebase 문서
        DocumentReference questionRef = db
                .collection("courses")
                .document(courseId)
                .collection("questions")
                .document(question.id);

        // 공감 사용자 목록과 공감 수를 함께 갱신하여 동시 변경에 대응
        db.runTransaction(transaction -> {

            // 현재 Firebase에 저장된 질문 조회
            DocumentSnapshot snapshot =
                    transaction.get(questionRef);

            // 공감한 사용자 목록
            List<?> likedUsers =
                    (List<?>) snapshot.get("likedUsers");

            // 현재 공감 수
            Long count = snapshot.getLong("likeCount");

            long likeCount = count != null ? count : 0;

            // 이미 공감했는지 확인
            boolean isLiked =
                    likedUsers != null &&
                            likedUsers.contains(uid);

            if (isLiked) {

                // 공감 취소
                transaction.update(questionRef,
                        "likedUsers",
                        FieldValue.arrayRemove(uid));

                transaction.update(questionRef,
                        "likeCount",
                        Math.max(0, likeCount - 1));

            } else {

                // 공감 추가
                transaction.update(questionRef,
                        "likedUsers",
                        FieldValue.arrayUnion(uid));

                transaction.update(questionRef,
                        "likeCount",
                        likeCount + 1);
            }

            return null;

        }).addOnSuccessListener(unused -> {

            Toast.makeText(this,
                    "공감 상태가 변경되었습니다.",
                    Toast.LENGTH_SHORT).show();

        }).addOnFailureListener(e -> {

            Toast.makeText(this,
                    "공감 처리 실패",
                    Toast.LENGTH_SHORT).show();

            Log.e("FirebaseTest", "공감 처리 실패", e);
        });
    }
    // 과목과 사용자별로 첫 경고 확인 여부를 구분하는 키 생성
    private String getWarningKey() {
        return courseId + "_" + FirebaseAuth.getInstance().getUid();
    }

    // 기기에 저장된 첫 경고 확인 여부 조회
    private boolean isWarningConfirmed() {
        return getSharedPreferences("WarningPrefs", MODE_PRIVATE)
                .getBoolean(getWarningKey(), false);
    }

    // 첫 경고 확인 여부를 SharedPreferences에 저장
    private void saveWarningConfirmed() {
        getSharedPreferences("WarningPrefs", MODE_PRIVATE)
                .edit().putBoolean(getWarningKey(), true).apply();
    }
    // 첫 번째 경고 안내창 표시
    private void showWarningDialog() {

        View view = getLayoutInflater()
                .inflate(R.layout.dialog_warning, null);

        AlertDialog dialog =
                new AlertDialog.Builder(this)
                        .setView(view)
                        .create();

        Button buttonConfirm =
                view.findViewById(R.id.buttonConfirm);

        buttonConfirm.setOnClickListener(v -> {
            saveWarningConfirmed();
            dialog.dismiss();
        });

        dialog.show();
    }
    // 현재 과목의 수강생 문서를 실시간으로 감시
    private void listenWarningCount() {

        String uid = FirebaseAuth.getInstance().getUid();

        if (uid == null || courseId == null) {
            return;
        }

        EditText editQuestion = findViewById(R.id.editQuestion);
        Button btnSubmit = findViewById(R.id.btnSubmit);

        warningListener = db.collection("courses")
                .document(courseId)
                .collection("members")
                .document(uid)
                .addSnapshotListener((document, error) -> {

                    if (error != null) {
                        Log.e("WarningTest", "경고 감지 실패", error);
                        return;
                    }

                    if (document == null || !document.exists()) {
                        return;
                    }

                    Long count = document.getLong("warningCount");
                    long warningCount = count == null ? 0 : count;

                    // 질문 작성 가능 여부 설정
                    editQuestion.setEnabled(warningCount < 2);
                    btnSubmit.setEnabled(warningCount < 2);

                    // 경고 횟수가 증가했을 때만 팝업 표시
                    if (warningCount > lastWarningCount) {

                        if (warningCount >= 2) {
                            showBlockedDialog();

                        } else if (warningCount == 1 && !isWarningConfirmed() ) {
                            showWarningDialog();
                        }
                    }

                    // 다음 경고 변경 감지를 위해 현재 횟수 기록
                    lastWarningCount = warningCount;
                });
    }
    // 질문 등록 직전 서버에서 최신 경고 횟수를 다시 확인
    private void checkWarningBeforeSubmit() {

        String uid = FirebaseAuth.getInstance().getUid();

        if (uid == null || courseId == null) {
            Toast.makeText(this,
                    "사용자 또는 강의 정보를 확인할 수 없습니다.",
                    Toast.LENGTH_SHORT).show();
            return;
        }

        db.collection("courses")
                .document(courseId)
                .collection("members")
                .document(uid)
                .get(Source.SERVER)
                .addOnSuccessListener(document -> {

                    if (!document.exists()) {
                        Toast.makeText(this,
                                "강의 수강 정보를 찾을 수 없습니다.",
                                Toast.LENGTH_SHORT).show();
                        return;
                    }
                    Long count = document.getLong("warningCount");
                    long warningCount = count == null ? 0 : count;
                    // 경고 2회 이상
                    if (warningCount >= 2) {
                        showBlockedDialog();
                        return;
                    }
                    // 질문 등록
                    submitQuestion();
                })
                .addOnFailureListener(e -> {

                    new AlertDialog.Builder(this)
                            .setTitle("경고 정보 조회 실패")
                            .setMessage(e.getMessage())
                            .setPositiveButton("확인", null)
                            .show();

                });
    }
    // 경고 2회 누적에 따른 질문 작성 제한 안내
    private void showBlockedDialog() {
        View view = getLayoutInflater()
                .inflate(R.layout.dialog_blocked, null);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setView(view)
                .create();

        Button buttonConfirm =
                view.findViewById(R.id.buttonBlockedConfirm);

        buttonConfirm.setOnClickListener(v -> dialog.dismiss());

        dialog.show();
    }
    private void sortQuestions() {

        Collections.sort(questionList, (a, b) -> {

            // 공감순 정렬
            if (sortType == 1) {

                int result = Long.compare(
                        b.likeCount, a.likeCount);

                if (result != 0) {
                    return result;
                }
            }

            // 시간 정보가 없는 질문은 뒤로 배치
            if (a.createdAt == null && b.createdAt == null)
                return 0;

            if (a.createdAt == null)
                return 1;

            if (b.createdAt == null)
                return -1;

            // 최신 질문부터 정렬
            return b.createdAt.compareTo(a.createdAt);
        });

        adapter.notifyDataSetChanged();
    }
    @Override
    // 화면 종료 시 질문 및 경고 리스너 해제
    protected void onDestroy() {
        super.onDestroy();

        if (listener != null) {
            listener.remove();
        }

        if (warningListener != null) {
            warningListener.remove();
        }
    }
}