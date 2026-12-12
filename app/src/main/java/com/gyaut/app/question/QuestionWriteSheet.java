package com.gyaut.app.question;

import android.util.Log;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.Source;
import com.gyaut.app.common.QuestionStatus;
import com.gyaut.app.common.FirestorePaths;
import com.gyaut.app.databinding.SheetQuestionWriteBinding;

import java.util.HashMap;
import java.util.Map;

// 질문 작성 시트 (수업 화면, 오늘의 질문 화면)
public final class QuestionWriteSheet {

    private static final int MIN_LENGTH = 5;

    // 경고 2회면 시트 대신 안내만
    public static void show(AppCompatActivity activity, String courseId, String sessionId) {
        String uid = FirebaseAuth.getInstance().getUid();
        if (uid == null) {
            return;
        }
        FirebaseFirestore db = FirebaseFirestore.getInstance();
        DocumentReference course = db.collection(FirestorePaths.COURSES).document(courseId);

        course.collection(FirestorePaths.MEMBERS).document(uid)
                .get(Source.SERVER)
                .addOnSuccessListener(member -> {
                    if (activity.isFinishing()) {
                        return;
                    }
                    Long count = member.getLong("warningCount");
                    long warnings = count != null ? count : 0;
                    if (warnings >= 2) {
                        new MaterialAlertDialogBuilder(activity)
                                .setMessage("경고 2회로 질문을 쓸 수 없어요")
                                .setPositiveButton("확인", null)
                                .show();
                    } else {
                        openSheet(activity, course, sessionId, uid, warnings == 1);
                    }
                })
                .addOnFailureListener(e ->
                        Toast.makeText(activity, "다시 시도해 주세요", Toast.LENGTH_SHORT).show());
    }

    private static void openSheet(AppCompatActivity activity, DocumentReference course,
                                  String sessionId, String uid, boolean warned) {
        BottomSheetDialog sheet = new BottomSheetDialog(activity);
        SheetQuestionWriteBinding binding = SheetQuestionWriteBinding.inflate(activity.getLayoutInflater());

        binding.tvWarning.setVisibility(warned ? View.VISIBLE : View.GONE);
        binding.btnSubmit.setOnClickListener(v -> {
            String content = binding.editQuestion.getText().toString().trim();
            if (content.replaceAll("\\s", "").length() < MIN_LENGTH) {
                binding.inputQuestion.setError("5글자 이상 입력해 주세요");
                return;
            }
            binding.inputQuestion.setError(null);
            binding.btnSubmit.setEnabled(false);
            save(activity, course, sessionId, uid, content, sheet, binding);
        });

        sheet.setContentView(binding.getRoot());
        sheet.getBehavior().setState(BottomSheetBehavior.STATE_EXPANDED);
        sheet.getBehavior().setSkipCollapsed(true);
        Window window = sheet.getWindow();
        if (window != null) {
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                    | WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        }
        binding.editQuestion.requestFocus();
        sheet.show();
    }

    // 지난 질문에 주차를 보여 주려고 같이 저장
    private static void save(AppCompatActivity activity, DocumentReference course, String sessionId,
                             String uid, String content, BottomSheetDialog sheet,
                             SheetQuestionWriteBinding binding) {
        course.collection(FirestorePaths.SESSIONS).document(sessionId).get()
                .addOnSuccessListener(session -> {
                    Long week = session.getLong("week");

                    Map<String, Object> question = new HashMap<>();
                    question.put("authorUid", uid);
                    question.put("content", content);
                    question.put("createdAt", FieldValue.serverTimestamp());
                    question.put("sessionId", sessionId);
                    question.put("week", week != null ? week : 0);
                    question.put("likeCount", 0);
                    question.put("status", QuestionStatus.VISIBLE);

                    course.collection(FirestorePaths.QUESTIONS).add(question)
                            .addOnSuccessListener(ref -> {
                                Log.d("Gyaut", "질문 등록: " + content);
                                Toast.makeText(activity, "질문을 올렸어요", Toast.LENGTH_SHORT).show();
                                sheet.dismiss();
                            })
                            .addOnFailureListener(e -> failed(activity, binding));
                })
                .addOnFailureListener(e -> failed(activity, binding));
    }

    private static void failed(AppCompatActivity activity, SheetQuestionWriteBinding binding) {
        binding.btnSubmit.setEnabled(true);
        Toast.makeText(activity, "질문을 올리지 못했어요", Toast.LENGTH_SHORT).show();
    }

    private QuestionWriteSheet() {}
}
