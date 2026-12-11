package com.gyaut.app.question;

import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.Query;
import com.gyaut.app.R;
import com.gyaut.app.common.FirestorePaths;
import com.gyaut.app.common.IntentKeys;
import com.gyaut.app.common.WindowInsetsHelper;
import com.gyaut.app.databinding.ActivityQuestionListBinding;

import java.util.ArrayList;
import java.util.List;

// 질문 목록. SESSION_ID가 있으면 그 수업의 오늘의 질문, 없으면 첫 수업부터 지난 질문 전부
public class QuestionListActivity extends AppCompatActivity {

    private ActivityQuestionListBinding binding;
    private FirebaseFirestore db;
    private ListenerRegistration questionListener;

    private String courseId;
    private String sessionId;
    private String uid;

    private final List<Question> allQuestions = new ArrayList<>();
    private final List<Question> shownQuestions = new ArrayList<>();
    private QuestionAdapter adapter;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        binding = ActivityQuestionListBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        WindowInsetsHelper.applyTo(binding.getRoot());

        db = FirebaseFirestore.getInstance();
        uid = FirebaseAuth.getInstance().getUid();
        courseId = getIntent().getStringExtra(IntentKeys.COURSE_ID);
        sessionId = getIntent().getStringExtra(IntentKeys.SESSION_ID);
        boolean readOnly = getIntent().getBooleanExtra(IntentKeys.READ_ONLY, false);

        if (courseId == null) {
            finish();
            return;
        }

        adapter = new QuestionAdapter(shownQuestions, uid, sessionId == null, readOnly,
                question -> toggleLike(question));
        binding.rvQuestions.setAdapter(adapter);

        binding.tvSubtitle.setText(sessionId != null ? "오늘의 질문" : "지난 질문");

        // 교수는 내가 쓴 질문이 없으니 내 질문 탭 숨김
        if (readOnly) {
            binding.btnSortMine.setVisibility(View.GONE);
        }
        // 수업 중인 학생만 여기서도 질문을 쓸 수 있음
        if (sessionId != null && !readOnly) {
            binding.btnWrite.setVisibility(View.VISIBLE);
            binding.btnWrite.setOnClickListener(v -> QuestionWriteSheet.show(this, courseId, sessionId));
        }

        binding.toggleSort.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (isChecked) {
                showQuestions();
            }
        });

        // 글자를 입력할 때마다 다시 거름
        binding.editSearch.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {}

            @Override
            public void afterTextChanged(Editable s) {
                showQuestions();
            }
        });

        binding.btnBack.setOnClickListener(v -> finish());

        db.collection(FirestorePaths.COURSES).document(courseId).get()
                .addOnSuccessListener(course -> binding.tvTitle.setText(course.getString("name")));
    }

    @Override
    protected void onStart() {
        super.onStart();
        listenQuestions();
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (questionListener != null) {
            questionListener.remove();
            questionListener = null;
        }
    }

    // 숨기지 않은 질문만. 정렬과 검색은 받은 뒤 화면에서
    private void listenQuestions() {
        Query query = db.collection(FirestorePaths.COURSES).document(courseId)
                .collection(FirestorePaths.QUESTIONS)
                .whereEqualTo("status", "visible");
        if (sessionId != null) {
            query = query.whereEqualTo("sessionId", sessionId);
        }

        questionListener = query.addSnapshotListener((value, error) -> {
            if (error != null || value == null) {
                Toast.makeText(this, "질문을 불러오지 못했어요", Toast.LENGTH_SHORT).show();
                return;
            }
            allQuestions.clear();
            for (DocumentSnapshot doc : value.getDocuments()) {
                allQuestions.add(Question.from(doc));
            }
            showQuestions();
        });
    }

    // 선택한 탭과 검색어에 맞춰 목록을 다시 만듦
    private void showQuestions() {
        String keyword = binding.editSearch.getText().toString().trim();
        int tab = binding.toggleSort.getCheckedButtonId();

        shownQuestions.clear();
        for (Question q : allQuestions) {
            if (tab == R.id.btnSortMine && !q.isMine(uid)) {
                continue;
            }
            if (!keyword.isEmpty() && (q.content == null || !q.content.contains(keyword))) {
                continue;
            }
            shownQuestions.add(q);
        }

        boolean byLikes = tab == R.id.btnSortLikes;
        shownQuestions.sort((a, b) -> {
            // 공감순: 공감 많은 순, 같으면 최신순 / 나머지: 최신순
            if (byLikes && a.likeCount != b.likeCount) {
                return Long.compare(b.likeCount, a.likeCount);
            }
            return Long.compare(b.createdAt, a.createdAt);
        });

        adapter.setRanked(byLikes);
        adapter.notifyDataSetChanged();

        binding.tvCount.setText("질문 " + shownQuestions.size() + "개");
        if (shownQuestions.isEmpty()) {
            binding.tvEmpty.setText(allQuestions.isEmpty() ? "질문이 없어요" : "검색 결과가 없어요");
            binding.tvEmpty.setVisibility(View.VISIBLE);
        } else {
            binding.tvEmpty.setVisibility(View.GONE);
        }
    }

    // 나도 궁금해요. 누른 사람 목록과 공감 수를 같이 바꿔서 동시에 눌러도 숫자가 맞게
    private void toggleLike(Question question) {
        if (uid == null) {
            return;
        }
        DocumentReference ref = db.collection(FirestorePaths.COURSES).document(courseId)
                .collection(FirestorePaths.QUESTIONS).document(question.id);

        db.runTransaction(transaction -> {
            DocumentSnapshot snapshot = transaction.get(ref);
            List<?> likedUsers = (List<?>) snapshot.get("likedUsers");
            boolean liked = likedUsers != null && likedUsers.contains(uid);

            if (liked) {
                transaction.update(ref,
                        "likedUsers", FieldValue.arrayRemove(uid),
                        "likeCount", FieldValue.increment(-1));
            } else {
                transaction.update(ref,
                        "likedUsers", FieldValue.arrayUnion(uid),
                        "likeCount", FieldValue.increment(1));
            }
            return null;
        }).addOnFailureListener(e ->
                Toast.makeText(this, "다시 눌러 주세요", Toast.LENGTH_SHORT).show());
    }
}
