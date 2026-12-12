package com.gyaut.app.question;

import android.os.Bundle;
import android.content.Intent;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.Log;
import android.view.View;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.gms.tasks.Task;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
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
import com.gyaut.app.common.QuestionStatus;
import com.gyaut.app.common.Texts;
import com.gyaut.app.common.WindowInsetsHelper;
import com.gyaut.app.databinding.ActivityQuestionListBinding;
import com.gyaut.app.databinding.DialogMemoBinding;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

// SESSION_ID가 있으면 오늘의 질문, 없으면 지난 질문 전체
public class QuestionListActivity extends AppCompatActivity {

    private ActivityQuestionListBinding binding;
    private FirebaseFirestore db;
    private ListenerRegistration questionListener;
    private ListenerRegistration memoListener;

    private String courseId;
    private String sessionId;
    private String uid;
    private boolean readOnly;
    private boolean archive;

    private final List<Question> allQuestions = new ArrayList<>();
    private final List<Object> rows = new ArrayList<>();
    private final Map<String, String> memos = new HashMap<>();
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
        readOnly = getIntent().getBooleanExtra(IntentKeys.READ_ONLY, false);
        archive = getIntent().getBooleanExtra(IntentKeys.ARCHIVE, false);
        if (archive) {
            readOnly = true;
        }

        if (courseId == null) {
            finish();
            return;
        }

        adapter = new QuestionAdapter(rows, memos, uid, sessionId == null, readOnly,
                question -> toggleLike(question), question -> editMemo(question));
        binding.rvQuestions.setAdapter(adapter);

        binding.tvSubtitle.setText(archive ? "지난 학기 질문"
                : sessionId != null ? "오늘의 질문" : "지난 질문");

        // 최신순은 오늘의 질문에만, 교수는 공감순 하나라 탭을 숨김
        if (sessionId == null) {
            binding.btnSortRecent.setVisibility(View.GONE);
        }
        if (readOnly) {
            binding.toggleSort.setVisibility(View.GONE);
        }
        if (sessionId != null && !readOnly) {
            binding.btnWrite.setVisibility(View.VISIBLE);
            binding.btnWrite.setOnClickListener(v -> QuestionWriteSheet.show(this, courseId, sessionId));
        }

        binding.toggleSort.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (isChecked) {
                showQuestions();
            }
        });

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
                .addOnSuccessListener(course -> {
                    binding.tvTitle.setText(course.getString("name"));
                    String previousLabel = course.getString("previousLabel");
                    if (previousLabel == null) {
                        return;
                    }
                    if (archive) {
                        binding.tvSubtitle.setText(previousLabel + " 질문");
                    } else if (sessionId == null) {
                        binding.btnArchive.setVisibility(View.VISIBLE);
                        binding.btnArchive.setOnClickListener(v -> openArchive());
                    }
                });
    }

    private void openArchive() {
        Intent intent = new Intent(this, QuestionListActivity.class);
        intent.putExtra(IntentKeys.COURSE_ID, courseId);
        intent.putExtra(IntentKeys.ARCHIVE, true);
        startActivity(intent);
    }

    @Override
    protected void onStart() {
        super.onStart();
        listenQuestions();
        if (!readOnly && uid != null) {
            listenMemos();
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (questionListener != null) {
            questionListener.remove();
            questionListener = null;
        }
        if (memoListener != null) {
            memoListener.remove();
            memoListener = null;
        }
    }

    private void listenQuestions() {
        Query query;
        if (archive) {
            query = db.collection(FirestorePaths.COURSES).document(courseId)
                    .collection(FirestorePaths.ARCHIVE);
        } else {
            query = db.collection(FirestorePaths.COURSES).document(courseId)
                    .collection(FirestorePaths.QUESTIONS)
                    .whereEqualTo("status", QuestionStatus.VISIBLE);
            if (sessionId != null) {
                query = query.whereEqualTo("sessionId", sessionId);
            }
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

    // 내 메모 (users/{uid}/memos/{질문})
    private void listenMemos() {
        memoListener = db.collection(FirestorePaths.USERS).document(uid)
                .collection(FirestorePaths.MEMOS)
                .addSnapshotListener((value, error) -> {
                    if (error != null || value == null) {
                        return;
                    }
                    memos.clear();
                    for (DocumentSnapshot doc : value.getDocuments()) {
                        memos.put(doc.getId(), doc.getString("content"));
                    }
                    adapter.notifyDataSetChanged();
                });
    }

    // 비우고 저장하면 메모 삭제
    private void editMemo(Question question) {
        DialogMemoBinding dialogBinding = DialogMemoBinding.inflate(getLayoutInflater());
        dialogBinding.editMemo.setText(memos.get(question.id));

        DocumentReference ref = db.collection(FirestorePaths.USERS).document(uid)
                .collection(FirestorePaths.MEMOS).document(question.id);

        new MaterialAlertDialogBuilder(this)
                .setTitle("메모")
                .setView(dialogBinding.getRoot())
                .setPositiveButton("저장", (dialog, which) -> {
                    String content = Texts.of(dialogBinding.editMemo).trim();
                    Task<Void> task;
                    if (content.isEmpty()) {
                        task = ref.delete();
                    } else {
                        Map<String, Object> memo = new HashMap<>();
                        memo.put("content", content);
                        task = ref.set(memo);
                    }
                    task.addOnSuccessListener(unused -> Log.d("Gyaut", "메모 저장: " + content))
                            .addOnFailureListener(e ->
                            Toast.makeText(this, "메모를 저장하지 못했어요", Toast.LENGTH_SHORT).show());
                })
                .setNegativeButton("취소", null)
                .show();
    }

    // 탭과 검색어로 거르고 정렬, 지난 질문은 최근 주차부터 주차별로
    private void showQuestions() {
        String keyword = binding.editSearch.getText().toString().trim();
        int tab = binding.toggleSort.getCheckedButtonId();
        boolean past = sessionId == null;

        List<Question> shownQuestions = new ArrayList<>();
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
            if (past && a.week != b.week) {
                return Long.compare(b.week, a.week);
            }
            if (byLikes && a.likeCount != b.likeCount) {
                return Long.compare(b.likeCount, a.likeCount);
            }
            return Long.compare(b.createdAt, a.createdAt);
        });

        rows.clear();
        for (int i = 0; i < shownQuestions.size(); i++) {
            Question q = shownQuestions.get(i);
            if (past && (i == 0 || shownQuestions.get(i - 1).week != q.week)) {
                rows.add(q.week);
            }
            rows.add(q);
        }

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

    // 나도 궁금해요 (누른 사람 목록과 공감 수를 같이 바꿈)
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
            return !liked;
        }).addOnSuccessListener(liked ->
                Log.d("Gyaut", (liked ? "공감: " : "공감 취소: ") + question.content)
        ).addOnFailureListener(e ->
                Toast.makeText(this, "다시 눌러 주세요", Toast.LENGTH_SHORT).show());
    }
}
