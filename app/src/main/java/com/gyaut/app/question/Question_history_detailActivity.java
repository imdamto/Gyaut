package com.gyaut.app.question;

import android.os.Bundle;
import android.util.Log;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;

import com.gyaut.app.R;
import com.gyaut.app.common.IntentKeys;
import com.gyaut.app.common.WindowInsetsHelper;

import java.util.ArrayList;

public class Question_history_detailActivity
        extends AppCompatActivity {

    private FirebaseFirestore db;

    private String courseId;
    private String sessionId;
    private String courseName;

    private TextView textCourseName;
    private TextView textSessionInfo;
    private TextView textQuestionCount;

    private ArrayList<Question> questionList;
    private MyQuestionAdapter adapter;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_question_history_detail);
        WindowInsetsHelper.applyTo(findViewById(R.id.main));

        db = FirebaseFirestore.getInstance();

        // 이전 화면에서 과목 ID와 수업 회차 ID 전달받기
        courseId = getIntent().getStringExtra(IntentKeys.COURSE_ID);
        sessionId = getIntent().getStringExtra(IntentKeys.SESSION_ID);

        if (courseId == null || sessionId == null
                || courseId.isEmpty() || sessionId.isEmpty()) {

            Toast.makeText(this,
                    "수업 정보를 찾을 수 없습니다.",
                    Toast.LENGTH_SHORT).show();

            finish();
            return;
        }

        textCourseName = findViewById(R.id.textCourseName);
        textSessionInfo = findViewById(R.id.textSessionInfo);
        textQuestionCount = findViewById(R.id.textQuestionCount);

        RecyclerView recyclerQuestions =
                findViewById(R.id.recyclerQuestions);

        recyclerQuestions.setLayoutManager(
                new LinearLayoutManager(this));

        questionList = new ArrayList<>();

        // 기존 내 질문 목록 Adapter 재사용
        adapter = new MyQuestionAdapter(questionList);

        recyclerQuestions.setAdapter(adapter);

        findViewById(R.id.btnBack)
                .setOnClickListener(v -> finish());

        loadCourseInfo();
    }

    // 과목 정보 조회
    private void loadCourseInfo() {

        db.collection("courses")
                .document(courseId)
                .get()
                .addOnSuccessListener(document -> {

                    if (!document.exists()) {
                        Toast.makeText(this,
                                "과목이 존재하지 않습니다.",
                                Toast.LENGTH_SHORT).show();
                        finish();
                        return;
                    }

                    courseName = document.getString("name");

                    if (courseName == null) {
                        courseName = "과목명 없음";
                    }

                    textCourseName.setText(courseName);

                    // 현재 진행 중인 수업인지 다시 확인
                    String liveSessionId =
                            document.getString("liveSessionId");

                    if (sessionId.equals(liveSessionId)) {
                        Toast.makeText(this,
                                "현재 진행 중인 수업입니다.",
                                Toast.LENGTH_SHORT).show();
                        finish();
                        return;
                    }

                    loadSessionInfo();
                })
                .addOnFailureListener(e -> {
                    textQuestionCount.setText("과목 조회 실패");
                    Log.e("QuestionHistoryDetail",
                            "과목 조회 실패", e);
                });
    }

    // 선택한 수업의 주차와 주제 조회
    private void loadSessionInfo() {

        db.collection("courses")
                .document(courseId)
                .collection("sessions")
                .document(sessionId)
                .get()
                .addOnSuccessListener(document -> {

                    if (!document.exists()) {
                        Toast.makeText(this,
                                "수업이 존재하지 않습니다.",
                                Toast.LENGTH_SHORT).show();
                        finish();
                        return;
                    }

                    Long week = document.getLong("week");
                    String topic = document.getString("topic");

                    String weekText = week == null
                            ? "주차 정보 없음" : week + "주차";

                    // 주제 없으면 "수업 주제 : 없음"
                    if (topic == null || topic.isEmpty()) {
                        topic = "없음";
                    }

                    textSessionInfo.setText(
                            weekText + " · 수업 주제 : " + topic);

                    loadQuestions();
                })
                .addOnFailureListener(e -> {
                    textQuestionCount.setText("수업 정보 조회 실패");
                    Log.e("QuestionHistoryDetail",
                            "수업 정보 조회 실패", e);
                });
    }

    // 선택한 수업 회차의 공개 질문 조회
    private void loadQuestions() {

        db.collection("courses")
                .document(courseId)
                .collection("questions")
                .whereEqualTo("sessionId", sessionId)
                .whereEqualTo("status", "visible")
                .get()
                .addOnSuccessListener(documents -> {

                    questionList.clear();

                    for (DocumentSnapshot document : documents) {

                        Question question =
                                document.toObject(Question.class);

                        if (question == null) {
                            continue;
                        }

                        question.id = document.getId();
                        question.courseId = courseId;
                        question.courseName = courseName;

                        questionList.add(question);
                    }

                    // 최근에 작성한 질문부터 정렬
                    questionList.sort((a, b) -> {

                        if (a.createdAt == null) {
                            return b.createdAt == null ? 0 : 1;
                        }

                        if (b.createdAt == null) {
                            return -1;
                        }

                        return b.createdAt.compareTo(a.createdAt);
                    });

                    if (questionList.isEmpty()) {
                        textQuestionCount.setText(
                                "등록된 공개 질문이 없습니다.");
                    } else {
                        textQuestionCount.setText(
                                "전체 질문 " + questionList.size() + "개");
                    }

                    adapter.notifyDataSetChanged();
                })
                .addOnFailureListener(e -> {

                    textQuestionCount.setText("질문 조회 실패");

                    Log.e("QuestionHistoryDetail",
                            "지난 질문 조회 실패", e);

                    Toast.makeText(this,
                            "질문을 불러오지 못했습니다.",
                            Toast.LENGTH_SHORT).show();
                });
    }
}