package com.gyaut.app.question;

import android.content.Intent;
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

public class Question_history_studentActivity
        extends AppCompatActivity {

    private FirebaseFirestore db;

    private String courseId;
    private String liveSessionId;

    private TextView textCourseName;
    private TextView textSessionCount;

    private ArrayList<QuestionSession> sessionList;
    private QuestionHistoryAdapter adapter;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_question_history_student);
        WindowInsetsHelper.applyTo(findViewById(R.id.main));

        db = FirebaseFirestore.getInstance();

        // 이전 Activity에서 전달받은 과목 ID
        courseId = getIntent().getStringExtra(IntentKeys.COURSE_ID);

        if (courseId == null || courseId.isEmpty()) {
            Toast.makeText(this,
                    "과목 정보를 찾을 수 없습니다.",
                    Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        textCourseName = findViewById(R.id.textCourseName);
        textSessionCount = findViewById(R.id.textSessionCount);

        RecyclerView recyclerSessions =
                findViewById(R.id.recyclerSessions);

        recyclerSessions.setLayoutManager(
                new LinearLayoutManager(this));

        sessionList = new ArrayList<>();

        adapter = new QuestionHistoryAdapter(sessionList, session -> {

            Intent intent = new Intent(
                    this, Question_history_detailActivity.class);

            intent.putExtra(IntentKeys.COURSE_ID, courseId);
            intent.putExtra(IntentKeys.SESSION_ID, session.id);

            startActivity(intent);
        });

        recyclerSessions.setAdapter(adapter);

        findViewById(R.id.btnBack)
                .setOnClickListener(v -> finish());

        loadCourseInfo();
    }

    // 과목명과 현재 진행 중인 수업 ID 조회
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

                    String courseName = document.getString("name");

                    textCourseName.setText(
                            courseName == null ? "지난 질문" : courseName);

                    liveSessionId =
                            document.getString("liveSessionId");

                    loadSessions();
                })
                .addOnFailureListener(e -> {
                    textSessionCount.setText("과목 정보 조회 실패");
                    Log.e("QuestionHistory", "과목 조회 실패", e);
                });
    }

    // 해당 과목의 지난 수업 회차 조회
    private void loadSessions() {

        db.collection("courses")
                .document(courseId)
                .collection("sessions")
                .get()
                .addOnSuccessListener(documents -> {

                    sessionList.clear();

                    for (DocumentSnapshot document : documents) {

                        // 현재 진행 중인 수업은 제외
                        if (document.getId().equals(liveSessionId)) {
                            continue;
                        }

                        QuestionSession session =
                                document.toObject(QuestionSession.class);

                        if (session == null) {
                            continue;
                        }

                        session.id = document.getId();

                        sessionList.add(session);
                    }

                    // 최근 수업부터 정렬
                    sessionList.sort((a, b) -> {

                        if (a.startedAt == null) {
                            return b.startedAt == null ? 0 : 1;
                        }

                        if (b.startedAt == null) {
                            return -1;
                        }

                        return b.startedAt.compareTo(a.startedAt);
                    });

                    if (sessionList.isEmpty()) {
                        textSessionCount.setText("지난 수업이 없습니다.");
                    } else {
                        textSessionCount.setText(
                                "지난 수업 " + sessionList.size() + "개");
                    }

                    adapter.notifyDataSetChanged();
                })
                .addOnFailureListener(e -> {

                    textSessionCount.setText("지난 수업 조회 실패");

                    Log.e("QuestionHistory", "수업 회차 조회 실패", e);

                    Toast.makeText(this,
                            "지난 수업을 불러오지 못했습니다.",
                            Toast.LENGTH_SHORT).show();
                });
    }
}