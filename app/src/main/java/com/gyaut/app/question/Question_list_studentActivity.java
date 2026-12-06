package com.gyaut.app.question;

import android.os.Bundle;
import android.util.Log;
import android.widget.TextView;
import android.widget.Toast;
import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;
import com.gyaut.app.R;
import com.gyaut.app.common.WindowInsetsHelper;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import android.widget.Spinner;
import android.widget.ArrayAdapter;
import android.widget.AdapterView;
import android.view.View;
import java.util.Collections;
public class Question_list_studentActivity extends AppCompatActivity {

    private FirebaseFirestore db;

    private ArrayList<Question> questionList;
    private MyQuestionAdapter adapter;

    private TextView textQuestionCount;
    private ListenerRegistration listener;
    // 0: 시간순, 1: 공감순
    private int sortType = 0;

    // 이미 조회한 강의 이름 저장
    private final Map<String, String> courseNames = new HashMap<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_question_list_student);
        WindowInsetsHelper.applyTo(findViewById(R.id.main));

        db = FirebaseFirestore.getInstance();

        textQuestionCount = findViewById(R.id.textQuestionCount);

        RecyclerView recyclerMyQuestions =
                findViewById(R.id.recyclerMyQuestions);

        recyclerMyQuestions.setLayoutManager(
                new LinearLayoutManager(this));

        questionList = new ArrayList<>();
        adapter = new MyQuestionAdapter(questionList);

        recyclerMyQuestions.setAdapter(adapter);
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
        // 뒤로가기
        findViewById(R.id.btnBack)
                .setOnClickListener(v -> finish());
    }

    // 모든 강의에서 본인이 작성한 질문 조회
    private void loadMyQuestions() {

        String uid = FirebaseAuth.getInstance().getUid();

        if (uid == null) {
            Toast.makeText(this,
                    "로그인이 필요합니다.",
                    Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        listener = db.collectionGroup("questions")
                .whereEqualTo("authorUid", uid)
                .addSnapshotListener((value, error) -> {

                    if (error != null) {

                        Log.e("MyQuestions",
                                "내 질문 조회 실패", error);

                        textQuestionCount.setText("질문 조회 실패");

                        Toast.makeText(this,
                                "질문 목록을 불러오지 못했습니다.",
                                Toast.LENGTH_SHORT).show();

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

                        if (question == null) {
                            continue;
                        }

                        question.id = document.getId();

                        // 질문 문서의 상위 강의 문서 확인
                        DocumentReference courseRef =
                                document.getReference()
                                        .getParent().getParent();

                        if (courseRef == null) {
                            continue;
                        }

                        question.courseId = courseRef.getId();

                        question.courseName = courseNames.getOrDefault(
                                question.courseId, "강의명 불러오는 중...");

                        questionList.add(question);
                    }
                    sortQuestions();
                    textQuestionCount.setText(
                            "전체 질문 " + questionList.size() + "개");

                    adapter.notifyDataSetChanged();

                    // 각 질문이 작성된 강의의 이름 조회
                    for (Question question : questionList) {
                        loadCourseName(question.courseId);
                    }
                });
    }

    // 강의 ID를 이용하여 강의 이름 조회
    private void loadCourseName(String courseId) {

        // 이미 조회 중이거나 조회한 강의는 중복 조회하지 않음
        if (courseNames.containsKey(courseId)) {
            return;
        }

        courseNames.put(courseId, "강의명 불러오는 중...");

        db.collection("courses")
                .document(courseId)
                .get()
                .addOnSuccessListener(document -> {

                    String name = document.getString("name");

                    if (name == null) {
                        name = "강의 정보 없음";
                    }

                    updateCourseName(courseId, name);
                })
                .addOnFailureListener(e -> {

                    updateCourseName(courseId, "강의명 조회 실패");

                    Log.e("MyQuestions", "강의명 조회 실패", e);
                });
    }
    private void sortQuestions() {

        Collections.sort(questionList, (a, b) -> {

            // 공감순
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

            // 최신 질문 우선
            return b.createdAt.compareTo(a.createdAt);
        });

        adapter.notifyDataSetChanged();
    }

    // 동일한 강의에 속하는 질문들의 강의명 갱신
    private void updateCourseName(String courseId, String name) {

        courseNames.put(courseId, name);

        for (Question question : questionList) {

            if (courseId.equals(question.courseId)) {
                question.courseName = name;
            }
        }

        adapter.notifyDataSetChanged();
    }

    // 화면이 표시될 때 실시간 질문 조회 시작
    @Override
    protected void onStart() {
        super.onStart();
        courseNames.clear();
        loadMyQuestions();
    }

    // 화면을 벗어나면 실시간 리스너 해제
    @Override
    protected void onStop() {
        super.onStop();

        if (listener != null) {
            listener.remove();
            listener = null;
        }
    }
}