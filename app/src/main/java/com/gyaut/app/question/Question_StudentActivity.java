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
public class Question_StudentActivity extends AppCompatActivity {
    FirebaseFirestore db;
    RecyclerView recyclerQuestions;
    String courseId = "gurWkCHnAtpHnFcaEjOu";
    String sessionId = "test-session";
    ArrayList<Question> questionList;
    QuestionAdapter adapter;
    ListenerRegistration listener;
    ListenerRegistration warningListener;
    long lastWarningCount = 0;
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // 질문 입력 화면 연결
        setContentView(R.layout.activity_question);
        // 수업 화면에서 넘겨준 과목, 수업 아이디 받기 (임시 메뉴로 오면 위 기본값 그대로)
        if (getIntent().getStringExtra(IntentKeys.COURSE_ID) != null) {
            courseId = getIntent().getStringExtra(IntentKeys.COURSE_ID);
            sessionId = getIntent().getStringExtra(IntentKeys.SESSION_ID);
        }
        // 1. 화면의 입력창과 버튼 연결
        Button btnSubmit = findViewById(R.id.btnSubmit);
        // 2. Firebase 객체 생성
        FirebaseAuth auth = FirebaseAuth.getInstance();
        db = FirebaseFirestore.getInstance();
        // 로그인 전에는 버튼 비활성화
        btnSubmit.setEnabled(false);
// 3. 기존 로그인 정보 사용
        boolean isLoggedIn = auth.getCurrentUser() != null
                && !auth.getCurrentUser().isAnonymous();

        btnSubmit.setEnabled(isLoggedIn);

        if (isLoggedIn) {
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
        loadQuestions();
        if (isLoggedIn) {
            // 시연용 경고 확인 기록 초기화
            getSharedPreferences("WarningPrefs", MODE_PRIVATE)
                    .edit()
                    .remove(courseId + "_" + auth.getUid())
                    .apply();

            listenWarningCount();
        }
    }
    private void submitQuestion() {

        EditText editQuestion = findViewById(R.id.editQuestion);

        FirebaseAuth auth = FirebaseAuth.getInstance();

        String content = editQuestion.getText()
                .toString().trim();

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
        question.put("sessionId", sessionId);
        question.put("status", "visible");
        question.put("topic", "RecyclerView");
        question.put("week", 10);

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
    private void loadQuestions() {

        listener = db.collection("courses")
                .document(courseId)
                .collection("questions")
                .whereEqualTo("status", "visible")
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

                    adapter.notifyDataSetChanged();
                });
    }
    private void toggleLike(Question question) {

        String uid = FirebaseAuth.getInstance().getUid();

        if (uid == null) {
            Toast.makeText(this,
                    "로그인이 필요합니다.",
                    Toast.LENGTH_SHORT).show();
            return;
        }

        // 공감할 질문의 Firebase 문서
        DocumentReference questionRef = db
                .collection("courses")
                .document(courseId)
                .collection("questions")
                .document(question.id);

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
    private String getWarningKey() {
        return courseId + "_" + FirebaseAuth.getInstance().getUid();
    }

    private boolean isWarningConfirmed() {
        return getSharedPreferences("WarningPrefs", MODE_PRIVATE)
                .getBoolean(getWarningKey(), false);
    }

    private void saveWarningConfirmed() {
        getSharedPreferences("WarningPrefs", MODE_PRIVATE)
                .edit().putBoolean(getWarningKey(), true).apply();
    }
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

                    lastWarningCount = warningCount;
                });
    }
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
    @Override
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