package com.gyaut.app.realtime;

import android.content.Intent;
import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.widget.Toast;
import android.os.CountDownTimer;
import android.os.Handler;
import android.os.Looper;

import com.gyaut.app.R;
import com.google.firebase.firestore.FirebaseFirestore;
import com.gyaut.app.common.FirestorePaths;

import com.gyaut.app.common.IntentKeys;
import com.gyaut.app.common.WindowInsetsHelper;
import com.gyaut.app.databinding.ActivityClassBinding;
import com.gyaut.app.question.QuestionListActivity;
import com.gyaut.app.question.QuestionWriteSheet;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.Timestamp;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.ListenerRegistration;

import java.util.List;
import java.util.HashMap;
import java.util.Map;
import java.util.ArrayList;

public class ClassActivity extends AppCompatActivity {

    private ActivityClassBinding binding;
    private FirebaseFirestore db;
    private CountDownTimer timer;
    private ListenerRegistration confusionListener;
    private ListenerRegistration courseListener;
    // 학생들이 누른 시각 (3분 안에 누른 사람을 다시 셀 때 씀)
    private List<Long> pressedTimes = new ArrayList<>();
    private Handler handler = new Handler(Looper.getMainLooper());

    private String courseId;
    private String sessionId;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        binding = ActivityClassBinding.inflate(getLayoutInflater());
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

        binding.btnWrite.setOnClickListener(v -> QuestionWriteSheet.show(this, courseId, sessionId));

        binding.btnQuestions.setOnClickListener(v -> {
            Intent intent = new Intent(ClassActivity.this, QuestionListActivity.class);
            intent.putExtra(IntentKeys.COURSE_ID, courseId);
            intent.putExtra(IntentKeys.SESSION_ID, sessionId);
            startActivity(intent);
        });

        binding.cardGyaut.setOnClickListener(v -> pressGyaut());

        binding.btnBack.setOnClickListener(v -> finish());
    }

    // 과목명, 시간표, 주차, 주제 불러오기
    private void loadClassInfo() {
        db.collection(FirestorePaths.COURSES).document(courseId).get()
                .addOnSuccessListener(course -> {
                    binding.tvCourseName.setText(course.getString("name"));

                    List<String> schedule = (List<String>) course.get("schedule");
                    if (schedule != null) {
                        binding.tvSchedule.setText(String.join("\n", schedule));
                    }
                })
                .addOnFailureListener(e ->
                        Toast.makeText(this, "수업 정보를 불러오지 못했어요", Toast.LENGTH_SHORT).show());

        db.collection(FirestorePaths.COURSES).document(courseId)
                .collection(FirestorePaths.SESSIONS).document(sessionId).get()
                .addOnSuccessListener(session -> {
                    Long week = session.getLong("week");
                    String topic = session.getString("topic");

                    binding.tvCourseInfo.setText(week + "주차");

                    // 주제는 교수님이 안 쓸 수도 있음
                    if (topic != null && !topic.isEmpty()) {
                        binding.tvTopic.setText(topic);
                        binding.topicBox.setVisibility(View.VISIBLE);
                    }
                });
    }

    // 갸웃: confusion/{내 uid}에 누른 시각 저장
    private void pressGyaut() {
        String uid = FirebaseAuth.getInstance().getUid();
        if (uid == null) {
            Toast.makeText(this, "로그인이 필요해요", Toast.LENGTH_SHORT).show();
            return;
        }
        binding.cardGyaut.animate().scaleX(0.94f).scaleY(0.94f).setDuration(80)
                .withEndAction(() ->
                        binding.cardGyaut.animate().scaleX(1f).scaleY(1f).setDuration(120));

        if (timer != null) {
            cancelGyaut(uid);
            return;
        }

        Map<String, Object> data = new HashMap<>();
        data.put("pressedAt", FieldValue.serverTimestamp());

        // 문서 ID가 내 uid라서 다시 누르면 덮어써짐 (1인 1표)
        db.collection(FirestorePaths.COURSES).document(courseId)
                .collection(FirestorePaths.SESSIONS).document(sessionId)
                .collection(FirestorePaths.CONFUSION).document(uid)
                .set(data)
                .addOnSuccessListener(unused -> Log.d("Gyaut", "갸웃 누름"))
                .addOnFailureListener(e ->
                        Toast.makeText(this, "전달하지 못했어요", Toast.LENGTH_SHORT).show());
        startTimer(FirestorePaths.CONFUSION_WINDOW_MS);
    }

    // 3분 타이머. 링 두 개가 꽉 찼다가 같이 줄어듦
    private void startTimer(long millis) {
        if (timer != null) {
            timer.cancel();
        }

        binding.gyautFace.setBackgroundResource(R.drawable.bg_gyaut_pressed);
        binding.tvGyautMark.setText("!");
        binding.tvGyautTitle.setText("이해했어요");

        timer = new CountDownTimer(millis, 100) {
            @Override
            public void onTick(long millisUntilFinished) {
                int progress = (int) (millisUntilFinished * 1000 / FirestorePaths.CONFUSION_WINDOW_MS);
                binding.ringTimer.setProgress(progress);
                binding.ringOuter.setProgress(progress);
            }

            @Override
            public void onFinish() {
                showNormal();
                timer = null;
            }
        };
        timer.start();
    }


    private void cancelGyaut(String uid) {
        timer.cancel();
        timer = null;
        showNormal();

        db.collection(FirestorePaths.COURSES).document(courseId)
                .collection(FirestorePaths.SESSIONS).document(sessionId)
                .collection(FirestorePaths.CONFUSION).document(uid)
                .delete()
                .addOnSuccessListener(unused -> Log.d("Gyaut", "갸웃 취소"))
                .addOnFailureListener(e ->
                        Toast.makeText(this, "취소하지 못했어요", Toast.LENGTH_SHORT).show());
    }

    private void showNormal() {
        binding.ringTimer.setProgress(1000);
        binding.ringOuter.setProgress(1000);
        binding.gyautFace.setBackgroundResource(R.drawable.bg_gyaut_normal);
        binding.tvGyautMark.setText("?");
        binding.tvGyautTitle.setText("갸웃");
    }

    @Override
    protected void onStart() {
        super.onStart();
        listenConfusion();
        handler.post(recount);
        listenClassEnd();
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (confusionListener != null) {
            confusionListener.remove();
            confusionListener = null;
        }
        if (courseListener != null) {
            courseListener.remove();
            courseListener = null;
        }
        handler.removeCallbacks(recount);
    }

    private void listenConfusion() {
        String myUid = FirebaseAuth.getInstance().getUid();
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
                            long time = pressedAt.toDate().getTime();
                            pressedTimes.add(time);

                            // 다시 들어왔을 때 내 3분이 남아 있으면 이어서
                            if (doc.getId().equals(myUid) && timer == null) {
                                long left = time + FirestorePaths.CONFUSION_WINDOW_MS
                                        - System.currentTimeMillis();
                                if (left > 0) {
                                    startTimer(left);
                                }
                            }
                        }
                    }
                    updateCount();
                });
    }

    // 교수님이 수업을 끝내면 (liveSessionId가 지워지면) 화면 닫기
    private void listenClassEnd() {
        courseListener = db.collection(FirestorePaths.COURSES).document(courseId)
                .addSnapshotListener((doc, error) -> {
                    if (error != null || doc == null) {
                        return;
                    }
                    String liveSessionId = doc.getString("liveSessionId");
                    if (!sessionId.equals(liveSessionId)) {
                        Log.d("Gyaut", "수업 종료됨");
                        Toast.makeText(this, "수업이 끝났어요", Toast.LENGTH_SHORT).show();
                        finish();
                    }
                });
    }

    private void updateCount() {
        long now = System.currentTimeMillis();
        int count = 0;
        for (long time : pressedTimes) {
            if (now - time < FirestorePaths.CONFUSION_WINDOW_MS) {
                count++;
            }
        }
        binding.tvGyautCount.setText(count + "명");
    }

    // 3분 지난 사람이 빠지게 1초마다 다시 셈
    private final Runnable recount = new Runnable() {
        @Override
        public void run() {
            updateCount();
            handler.postDelayed(this, 1000);
        }
    };

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (timer != null) {
            timer.cancel();
        }
    }
}