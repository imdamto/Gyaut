package com.gyaut.app.course;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.widget.Button;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.timepicker.MaterialTimePicker;
import com.google.android.material.timepicker.TimeFormat;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldPath;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.WriteBatch;
import com.gyaut.app.R;
import com.gyaut.app.common.FirestorePaths;
import com.gyaut.app.common.IntentKeys;
import com.gyaut.app.common.QuestionStatus;
import com.gyaut.app.common.Texts;
import com.gyaut.app.common.UserRole;
import com.gyaut.app.common.WindowInsetsHelper;
import com.gyaut.app.databinding.ActivityCreateCourseBinding;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

// 과목 개설, 수정 화면. 과목 ID를 받으면 수정
public class CreateCourseActivity extends AppCompatActivity {

    // 참여 코드 글자 (헷갈리는 I, O, 0, 1 제외)
    private static final String CODE_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final int CODE_LENGTH = 6;

    private ActivityCreateCourseBinding binding;
    private FirebaseFirestore db;
    private String uid;
    private String editCourseId;  // 개설할 때는 null

    // 월~금 순서
    private int[] dayButtonIds;
    private View[] timeRows;
    private Button[] timeButtons;
    private final int[] starts = {540, 540, 540, 540, 540};  // 시작 시각 (분, 540 = 09:00)
    private String previousCourseId;
    private String previousLabel;
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        binding = ActivityCreateCourseBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        WindowInsetsHelper.applyTo(binding.getRoot());

        db = FirebaseFirestore.getInstance();
        uid = FirebaseAuth.getInstance().getCurrentUser().getUid();

        dayButtonIds = new int[]{R.id.btnDayMon, R.id.btnDayTue, R.id.btnDayWed, R.id.btnDayThu, R.id.btnDayFri};
        timeRows = new View[]{binding.rowMon, binding.rowTue, binding.rowWed, binding.rowThu, binding.rowFri};
        timeButtons = new Button[]{binding.btnTimeMon, binding.btnTimeTue, binding.btnTimeWed,
                binding.btnTimeThu, binding.btnTimeFri};

        for (int i = 0; i < timeButtons.length; i++) {
            int day = i;
            timeButtons[i].setOnClickListener(v -> pickTime(day));
        }

        binding.toggleLength.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (checkedId == R.id.btnLengthCustom) {
                binding.inputLength.setVisibility(isChecked ? View.VISIBLE : View.GONE);
            }
        });

        // 고른 요일의 시간 줄만 보이게
        binding.toggleDay.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            for (int i = 0; i < dayButtonIds.length; i++) {
                if (dayButtonIds[i] == checkedId) {
                    timeRows[i].setVisibility(isChecked ? View.VISIBLE : View.GONE);
                }
            }
        });

        editCourseId = getIntent().getStringExtra(IntentKeys.COURSE_ID);
        if (editCourseId != null) {
            binding.tvTitle.setText("과목 수정");
            binding.tvSubtitle.setText("참여 코드는 바뀌지 않아요");
            binding.btnCreate.setText("저장하기");
            loadCourse();
        } else {
            showDefaultSemester();
            binding.layoutPrevious.setVisibility(View.VISIBLE);
            binding.btnPrevious.setOnClickListener(v -> pickPrevious());
        }

        binding.btnCreate.setOnClickListener(v -> tryCreate());
        binding.btnBack.setOnClickListener(v -> finish());
    }

    // 3~8월 1학기, 9~12월 2학기, 1~2월 전년도 2학기
    private void showDefaultSemester() {
        Calendar now = Calendar.getInstance();
        int year = now.get(Calendar.YEAR);
        int month = now.get(Calendar.MONTH) + 1;
        if (month <= 2) {
            year--;
        }
        binding.editYear.setText(String.valueOf(year));
        binding.editTerm.setText(month >= 3 && month <= 8 ? "1" : "2");
    }

    private void pickPrevious() {
        db.collection(FirestorePaths.USERS).document(uid)
                .collection(FirestorePaths.MY_COURSES)
                .get()
                .addOnSuccessListener(myCourses -> {
                    List<String> ids = new ArrayList<>();
                    for (DocumentSnapshot doc : myCourses.getDocuments()) {
                        ids.add(doc.getId());
                    }
                    if (ids.isEmpty()) {
                        Toast.makeText(this, "가져올 과목이 없어요", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    db.collection(FirestorePaths.COURSES)
                            .whereIn(FieldPath.documentId(), ids)
                            .get()
                            .addOnSuccessListener(courses -> showPreviousDialog(courses.getDocuments()));
                })
                .addOnFailureListener(e ->
                        Toast.makeText(this, "과목 목록을 불러오지 못했어요", Toast.LENGTH_SHORT).show());
    }

    private void showPreviousDialog(List<DocumentSnapshot> courses) {
        String[] labels = new String[courses.size()];
        for (int i = 0; i < courses.size(); i++) {
            DocumentSnapshot doc = courses.get(i);
            String semester = doc.getString("semester");
            labels[i] = (semester != null ? semester + " " : "") + doc.getString("name");
        }

        new MaterialAlertDialogBuilder(this)
                .setTitle("어느 과목의 질문을 가져올까요?")
                .setItems(labels, (dialog, which) -> {
                    previousCourseId = courses.get(which).getId();
                    previousLabel = labels[which];
                    binding.btnPrevious.setText(previousLabel);
                })
                .setNeutralButton("가져오지 않음", (dialog, which) -> {
                    previousCourseId = null;
                    previousLabel = null;
                    binding.btnPrevious.setText("가져오기");
                })
                .show();
    }
    // "2026년 2학기"에서 숫자만 꺼내 칸에 채움
    private void showSemester(String semester) {
        if (semester == null) {
            return;
        }
        String[] numbers = semester.replaceAll("[^0-9]+", " ").trim().split(" ");
        if (numbers.length == 2) {
            binding.editYear.setText(numbers[0]);
            binding.editTerm.setText(numbers[1]);
        }
    }

    // 수정: 지금 값을 입력칸에 채움
    private void loadCourse() {
        binding.btnCreate.setEnabled(false);
        db.collection(FirestorePaths.COURSES).document(editCourseId)
                .get()
                .addOnSuccessListener(doc -> {
                    Course course = Course.from(doc);
                    binding.editCourseName.setText(course.name);
                    binding.editSection.setText(course.section);
                    showSemester(doc.getString("semester"));
                    showSchedule(course.schedule);
                    binding.btnCreate.setEnabled(true);
                })
                .addOnFailureListener(e -> {
                    Toast.makeText(this, "과목 정보를 불러오지 못했어요", Toast.LENGTH_SHORT).show();
                    finish();
                });
    }

    private void showSchedule(List<String> schedule) {
        if (schedule == null) {
            return;
        }
        boolean hasMonday = false;
        for (String item : schedule) {
            int day = Course.dayOf(item);
            starts[day] = Course.startOf(item);
            timeButtons[day].setText(Course.clock(starts[day]));
            checkLength(Course.endOf(item) - starts[day]);
            binding.toggleDay.check(dayButtonIds[day]);
            if (day == 0) {
                hasMonday = true;
            }
        }
        // 월요일은 기본 선택이라 시간표에 없으면 해제
        if (!hasMonday && !schedule.isEmpty()) {
            binding.toggleDay.uncheck(R.id.btnDayMon);
        }
    }

    private void pickTime(int day) {
        MaterialTimePicker picker = new MaterialTimePicker.Builder()
                .setTimeFormat(TimeFormat.CLOCK_24H)
                .setHour(starts[day] / 60)
                .setMinute(starts[day] % 60)
                .setTitleText(Course.DAYS.charAt(day) + "요일 시작 시간")
                .build();
        picker.addOnPositiveButtonClickListener(v -> {
            starts[day] = picker.getHour() * 60 + picker.getMinute();
            timeButtons[day].setText(Course.clock(starts[day]));
        });
        picker.show(getSupportFragmentManager(), "time");
    }

    // 직접 입력 칸이 비어 있으면 0
    private int selectedLength() {
        int checked = binding.toggleLength.getCheckedButtonId();
        if (checked == R.id.btnLength75) {
            return 75;
        }
        if (checked == R.id.btnLength110) {
            return 110;
        }
        String text = Texts.of(binding.editLength).trim();
        return text.isEmpty() ? 0 : Integer.parseInt(text);
    }

    private void checkLength(int length) {
        if (length == 75) {
            binding.toggleLength.check(R.id.btnLength75);
        } else if (length == 110) {
            binding.toggleLength.check(R.id.btnLength110);
        } else {
            binding.toggleLength.check(R.id.btnLengthCustom);
            binding.editLength.setText(String.valueOf(length));
        }
    }

    private void tryCreate() {
        String name = Texts.of(binding.editCourseName).trim();
        String section = Texts.of(binding.editSection).trim();
        String year = Texts.of(binding.editYear).trim();
        String term = Texts.of(binding.editTerm).trim();

        binding.inputCourseName.setError(null);
        binding.inputYear.setError(null);
        binding.inputTerm.setError(null);
        binding.inputLength.setError(null);

        if (name.isEmpty()) {
            binding.inputCourseName.setError("과목명을 입력해 주세요");
            return;
        }
        if (year.length() != 4) {
            binding.inputYear.setError("연도 4자리");
            return;
        }
        if (!term.equals("1") && !term.equals("2")) {
            binding.inputTerm.setError("1 또는 2");
            return;
        }
        String semester = year + "년 " + term + "학기";

        int length = selectedLength();
        if (length < 10) {
            binding.inputLength.setError("10분 이상 입력해 주세요");
            return;
        }

        List<Integer> checkedIds = binding.toggleDay.getCheckedButtonIds();
        List<String> schedule = new ArrayList<>();
        for (int i = 0; i < dayButtonIds.length; i++) {
            if (checkedIds.contains(dayButtonIds[i])) {
                schedule.add(Course.scheduleItem(i, starts[i], length));
            }
        }

        if (editCourseId != null) {
            updateCourse(name, section, semester, schedule);
            return;
        }

        Map<String, Object> course = new HashMap<>();
        course.put("name", name);
        if (!section.isEmpty()) {
            course.put("section", section);
        }
        course.put("semester", semester);
        course.put("schedule", schedule);
        course.put("studentCount", 0);
        if (previousCourseId != null) {
            course.put("previousLabel", previousLabel);
        }

        setLoading(true);
        findUnusedCode(course);
    }

    // 수정: 참여 코드, 학생 수, 진행 중인 수업은 그대로
    private void updateCourse(String name, String section, String semester, List<String> schedule) {
        Map<String, Object> changes = new HashMap<>();
        changes.put("name", name);
        changes.put("section", section.isEmpty() ? FieldValue.delete() : section);
        changes.put("semester", semester);
        changes.put("schedule", schedule);

        setLoading(true);
        db.collection(FirestorePaths.COURSES).document(editCourseId)
                .update(changes)
                .addOnSuccessListener(unused -> {
                    Toast.makeText(this, "과목 정보를 저장했어요", Toast.LENGTH_SHORT).show();
                    finish();
                })
                .addOnFailureListener(e -> fail());
    }

    // 이미 쓰는 코드면 다시 만듦
    private void findUnusedCode(Map<String, Object> course) {
        String code = randomCode();
        db.collection(FirestorePaths.COURSES)
                .whereEqualTo("joinCode", code)
                .limit(1)
                .get()
                .addOnSuccessListener(snapshot -> {
                    if (snapshot.isEmpty()) {
                        course.put("joinCode", code);
                        saveCourse(course, code);
                    } else {
                        findUnusedCode(course);
                    }
                })
                .addOnFailureListener(e -> fail());
    }

    private String randomCode() {
        Random random = new Random();
        StringBuilder code = new StringBuilder();
        for (int i = 0; i < CODE_LENGTH; i++) {
            code.append(CODE_CHARS.charAt(random.nextInt(CODE_CHARS.length())));
        }
        return code.toString();
    }

    // 과목, 교수 멤버, 내 과목 목록을 한 번에 저장
    private void saveCourse(Map<String, Object> course, String code) {
        DocumentReference courseRef = db.collection(FirestorePaths.COURSES).document();

        Map<String, Object> member = new HashMap<>();
        member.put("role", UserRole.PROFESSOR);

        WriteBatch batch = db.batch();
        batch.set(courseRef, course);
        batch.set(courseRef.collection(FirestorePaths.MEMBERS).document(uid), member);
        batch.set(db.collection(FirestorePaths.USERS).document(uid)
                .collection(FirestorePaths.MY_COURSES).document(courseRef.getId()), new HashMap<>());

        batch.commit()
                .addOnSuccessListener(unused -> {
                    Log.d("Gyaut", "과목 개설: " + course.get("name") + ", 참여 코드 " + code);
                    if (previousCourseId != null) {
                        copyQuestions(courseRef, code);
                    } else {
                        showCode(code);
                    }
                })
                .addOnFailureListener(e -> fail());
    }


    private void copyQuestions(DocumentReference courseRef, String code) {
        db.collection(FirestorePaths.COURSES).document(previousCourseId)
                .collection(FirestorePaths.QUESTIONS)
                .whereEqualTo("status", QuestionStatus.VISIBLE)
                .get()
                .addOnSuccessListener(snapshot -> {
                    WriteBatch batch = db.batch();
                    for (DocumentSnapshot doc : snapshot.getDocuments()) {
                        Map<String, Object> question = new HashMap<>();
                        question.put("content", doc.getString("content"));
                        question.put("week", doc.get("week"));
                        question.put("likeCount", doc.get("likeCount"));
                        question.put("answered", Boolean.TRUE.equals(doc.getBoolean("answered")));
                        question.put("createdAt", doc.get("createdAt"));
                        batch.set(courseRef.collection(FirestorePaths.ARCHIVE).document(doc.getId()), question);
                    }
                    batch.commit()
                            .addOnSuccessListener(unused -> {
                                Log.d("Gyaut", "지난 학기 질문 " + snapshot.size() + "개 가져옴");
                                showCode(code);
                            })
                            .addOnFailureListener(e -> copyFail(code));
                })
                .addOnFailureListener(e -> copyFail(code));
    }

    private void copyFail(String code) {
        Toast.makeText(this, "지난 학기 질문을 가져오지 못했어요", Toast.LENGTH_SHORT).show();
        showCode(code);
    }

    private void showCode(String code) {
        new MaterialAlertDialogBuilder(this)
                .setTitle("과목을 만들었어요")
                .setMessage("참여 코드  " + code + "\n\n학생들에게 이 코드를 알려 주세요.")
                .setCancelable(false)
                .setPositiveButton("확인", (dialog, which) -> finish())
                .setNeutralButton("코드 복사", (dialog, which) -> {
                    ClipboardManager clipboard = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                    clipboard.setPrimaryClip(ClipData.newPlainText("참여 코드", code));
                    Toast.makeText(this, "코드를 복사했어요", Toast.LENGTH_SHORT).show();
                    finish();
                })
                .show();
    }

    private void fail() {
        setLoading(false);
        String message = editCourseId != null
                ? "저장하지 못했어요. 다시 시도해 주세요"
                : "과목을 만들지 못했어요. 다시 시도해 주세요";
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }

    private void setLoading(boolean loading) {
        boolean editing = editCourseId != null;
        binding.btnCreate.setEnabled(!loading);
        if (loading) {
            binding.btnCreate.setText(editing ? "저장하는 중..." : "만드는 중...");
        } else {
            binding.btnCreate.setText(editing ? "저장하기" : "개설하기");
        }
    }
}