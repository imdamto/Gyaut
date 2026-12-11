package com.gyaut.app.course;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.PopupMenu;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.WriteBatch;
import com.gyaut.app.R;
import com.gyaut.app.auth.LoginActivity;
import com.gyaut.app.common.FirestorePaths;
import com.gyaut.app.common.IntentKeys;
import com.gyaut.app.common.UserRole;
import com.gyaut.app.common.WindowInsetsHelper;
import com.gyaut.app.databinding.ActivityCourseListBinding;
import com.gyaut.app.databinding.SheetCourseBinding;
import com.gyaut.app.realtime.ClassActivity;
import com.gyaut.app.question.QuestionListActivity;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

// 내 과목 화면 (학생, 교수 같이 씀)
public class CourseListActivity extends AppCompatActivity {

    private ActivityCourseListBinding binding;
    private FirebaseAuth auth;
    private FirebaseFirestore db;
    private CourseAdapter adapter;
    private SessionStarter sessionStarter;
    private boolean professor;

    // 실시간 구독 (onStop에서 끊음)
    private ListenerRegistration myCoursesListener;
    private final Map<String, ListenerRegistration> courseListeners = new HashMap<>();
    private final Map<String, Course> courses = new HashMap<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        binding = ActivityCourseListBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        WindowInsetsHelper.applyTo(binding.getRoot());

        auth = FirebaseAuth.getInstance();
        db = FirebaseFirestore.getInstance();
        sessionStarter = new SessionStarter(this);

        adapter = new CourseAdapter(course -> openCourse(course));
        binding.listCourses.setAdapter(adapter);

        binding.btnMore.setOnClickListener(v -> showMenu());
        binding.btnAdd.setEnabled(false);

        loadUser(auth.getCurrentUser());
    }

    @Override
    protected void onStart() {
        super.onStart();
        listenMyCourses();
    }

    @Override
    protected void onStop() {
        super.onStop();
        stopListening();
    }

    private void loadUser(FirebaseUser user) {
        db.collection(FirestorePaths.USERS).document(user.getUid())
                .get()
                .addOnSuccessListener(doc -> {
                    String name = doc.getString("name");
                    boolean professor = UserRole.PROFESSOR.equals(doc.getString("role"));
                    showUser(name != null ? name : user.getEmail(), professor);
                })
                .addOnFailureListener(e -> {
                    binding.tvUser.setText(user.getEmail());
                    Toast.makeText(this, "내 정보를 불러오지 못했어요", Toast.LENGTH_SHORT).show();
                });
    }

    // 역할에 따라 + 버튼, 빈 목록 문구, 분반 표시, 다음 수업 카드가 달라짐
    private void showUser(String name, boolean professor) {
        this.professor = professor;
        binding.tvUser.setText(name + " · " + (professor ? "교수" : "학생"));

        binding.btnAdd.setEnabled(true);
        binding.btnAdd.setContentDescription(professor ? "과목 개설" : "과목 등록");
        binding.btnAdd.setOnClickListener(v -> startActivity(new Intent(this,
                professor ? CreateCourseActivity.class : JoinCourseActivity.class)));

        binding.textEmpty.setText(professor
                ? "아직 개설한 과목이 없어요\n오른쪽 위 + 로 과목을 만들어 보세요"
                : "아직 등록한 과목이 없어요\n오른쪽 위 + 로 교수님께 받은 코드를 입력해 보세요");

        adapter.setShowSection(professor);
        showNextClass();
    }

    // 교수는 분반까지, 학생은 과목명만
    private String courseTitle(Course course) {
        return professor ? course.titleText() : course.name;
    }

    private void showMenu() {
        PopupMenu menu = new PopupMenu(this, binding.btnMore);
        menu.getMenu().add("로그아웃");
        menu.setOnMenuItemClickListener(item -> {
            confirmLogout();
            return true;
        });
        menu.show();
    }

    // 교수는 과목 상세, 학생은 바텀시트
    private void openCourse(Course course) {
        if (professor) {
            Intent intent = new Intent(this, CourseDetailActivity.class);
            intent.putExtra(IntentKeys.COURSE_ID, course.id);
            startActivity(intent);
        } else {
            showCourseSheet(course);
        }
    }

    private void showCourseSheet(Course course) {
        BottomSheetDialog sheet = new BottomSheetDialog(this);
        SheetCourseBinding sheetBinding = SheetCourseBinding.inflate(getLayoutInflater());

        sheetBinding.tvSheetName.setText(course.name);
        sheetBinding.tvSheetInfo.setText(course.infoText());

        if (course.liveSessionId != null) {
            sheetBinding.tvSheetNext.setText("● LIVE · 지금 수업 중");
            sheetBinding.tvSheetNext.setTextColor(getColor(R.color.live));
            sheetBinding.btnSheetEnter.setVisibility(View.VISIBLE);
            sheetBinding.btnSheetEnter.setOnClickListener(v -> {
                sheet.dismiss();
                enterClass(course);
            });
        } else {
            long start = course.nextStartMillis(System.currentTimeMillis());
            if (start == Long.MAX_VALUE) {
                sheetBinding.tvSheetNext.setVisibility(View.GONE);
            } else {
                sheetBinding.tvSheetNext.setText("다음 수업 · " + Course.whenText(start));
            }
        }

        sheetBinding.btnSheetQuestions.setOnClickListener(v -> {
            sheet.dismiss();
            Intent intent = new Intent(this, QuestionListActivity.class);
            intent.putExtra(IntentKeys.COURSE_ID, course.id);
            startActivity(intent);
        });

        // 수강 취소는 거의 안 써서 ⋮ 안에
        sheetBinding.btnSheetMore.setOnClickListener(v -> {
            PopupMenu menu = new PopupMenu(this, sheetBinding.btnSheetMore);
            menu.getMenu().add("과목 삭제");
            menu.setOnMenuItemClickListener(item -> {
                confirmLeave(course, sheet);
                return true;
            });
            menu.show();
        });

        sheet.setContentView(sheetBinding.getRoot());
        sheet.show();
    }

    private void enterClass(Course course) {
        Intent intent = new Intent(this, ClassActivity.class);
        intent.putExtra(IntentKeys.COURSE_ID, course.id);
        intent.putExtra(IntentKeys.SESSION_ID, course.liveSessionId);
        startActivity(intent);
    }

    private void confirmLeave(Course course, BottomSheetDialog sheet) {
        new MaterialAlertDialogBuilder(this)
                .setMessage(course.name + " 해당 과목을 삭제할까요?")
                .setPositiveButton("과목 삭제", (dialog, which) -> {
                    sheet.dismiss();
                    leaveCourse(course);
                })
                .setNegativeButton("아니요", null)
                .show();
    }

    // 내 멤버, 내 과목 문서 삭제, 학생 수 -1
    private void leaveCourse(Course course) {
        String uid = auth.getCurrentUser().getUid();
        DocumentReference courseRef = db.collection(FirestorePaths.COURSES).document(course.id);

        WriteBatch batch = db.batch();
        batch.delete(courseRef.collection(FirestorePaths.MEMBERS).document(uid));
        batch.delete(db.collection(FirestorePaths.USERS).document(uid)
                .collection(FirestorePaths.MY_COURSES).document(course.id));
        batch.update(courseRef, "studentCount", FieldValue.increment(-1));

        batch.commit()
                .addOnSuccessListener(unused ->
                        Toast.makeText(this, "수강을 취소했어요", Toast.LENGTH_SHORT).show())
                .addOnFailureListener(e ->
                        Toast.makeText(this, "수강을 취소하지 못했어요. 다시 시도해 주세요", Toast.LENGTH_LONG).show());
    }

    // 내 과목 목록 (문서 ID가 과목 ID)
    private void listenMyCourses() {
        myCoursesListener = db.collection(FirestorePaths.USERS).document(auth.getCurrentUser().getUid())
                .collection(FirestorePaths.MY_COURSES)
                .addSnapshotListener((snapshot, error) -> {
                    if (error != null) {
                        Toast.makeText(this, "과목 목록을 불러오지 못했어요", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    Set<String> ids = new HashSet<>();
                    for (DocumentSnapshot doc : snapshot.getDocuments()) {
                        String courseId = doc.getId();
                        ids.add(courseId);
                        if (!courseListeners.containsKey(courseId)) {
                            courseListeners.put(courseId, listenCourse(courseId));
                        }
                    }

                    // 목록에서 빠진 과목은 구독을 끊고 지움
                    List<String> removed = new ArrayList<>();
                    for (String courseId : courseListeners.keySet()) {
                        if (!ids.contains(courseId)) {
                            removed.add(courseId);
                        }
                    }
                    for (String courseId : removed) {
                        courseListeners.get(courseId).remove();
                        courseListeners.remove(courseId);
                        courses.remove(courseId);
                    }
                    showCourses();
                });
    }

    private ListenerRegistration listenCourse(String courseId) {
        return db.collection(FirestorePaths.COURSES).document(courseId)
                .addSnapshotListener((doc, error) -> {
                    if (error != null) {
                        return;
                    }
                    if (!doc.exists()) {
                        courses.remove(courseId);  // 교수가 과목을 삭제함
                        showCourses();
                        return;
                    }
                    Course updated = Course.from(doc);
                    Course before = courses.put(courseId, updated);

                    // 보고 있는 동안 수업이 시작되면 학생에게 알림
                    boolean started = before != null
                            && before.liveSessionId == null
                            && updated.liveSessionId != null;
                    if (started && !professor) {
                        notifyStarted(updated);
                    }
                    showCourses();
                });
    }

    private void notifyStarted(Course course) {
        Snackbar.make(binding.getRoot(), course.name + " 수업이 시작됐어요", Snackbar.LENGTH_LONG)
                .setAction("입장", v -> enterClass(course))
                .show();
    }

    private void showCourses() {
        List<Course> list = new ArrayList<>(courses.values());
        Collections.sort(list, (a, b) -> String.valueOf(a.name).compareTo(String.valueOf(b.name)));
        adapter.setCourses(list);
        // 과목 문서를 받기 전에 빈 목록 문구가 잠깐 보이지 않게
        binding.textEmpty.setVisibility(courseListeners.isEmpty() ? View.VISIBLE : View.GONE);
        showNextClass();
    }

    // 다음 수업 카드: 수업 중인 과목, 없으면 가장 가까운 수업
    private void showNextClass() {
        long now = System.currentTimeMillis();
        Course live = null;
        Course next = null;
        long nextStart = Long.MAX_VALUE;
        for (Course course : courses.values()) {
            if (course.liveSessionId != null) {
                live = course;
            }
            long start = course.nextStartMillis(now);
            if (start < nextStart) {
                nextStart = start;
                next = course;
            }
        }

        if (live != null) {
            Course liveCourse = live;
            int liveColor = getColor(R.color.live);
            binding.cardNext.setStrokeColor(liveColor);
            binding.tvNextLabel.setTextColor(liveColor);
            binding.tvNextLabel.setText("● LIVE · 지금 수업 중");
            binding.tvNextName.setText(courseTitle(liveCourse));
            binding.btnNext.setVisibility(View.VISIBLE);
            binding.btnNext.setText(professor ? "교탁 모드 열기" : "입장하기");
            binding.btnNext.setOnClickListener(v -> {
                if (professor) {
                    SessionStarter.openPodium(this, liveCourse.id, liveCourse.liveSessionId);
                } else {
                    enterClass(liveCourse);
                }
            });
        } else if (next != null) {
            Course nextCourse = next;
            int primaryColor = getColor(R.color.primary);
            binding.cardNext.setStrokeColor(primaryColor);
            binding.tvNextLabel.setTextColor(primaryColor);
            binding.tvNextLabel.setText("다음 수업 · " + Course.whenText(nextStart));
            binding.tvNextName.setText(courseTitle(nextCourse));
            binding.btnNext.setVisibility(professor ? View.VISIBLE : View.GONE);
            binding.btnNext.setText("수업 시작");
            binding.btnNext.setOnClickListener(v -> sessionStarter.start(nextCourse.id));
        } else {
            binding.cardNext.setVisibility(View.GONE);
            return;
        }
        binding.cardNext.setVisibility(View.VISIBLE);
    }

    private void stopListening() {
        if (myCoursesListener != null) {
            myCoursesListener.remove();
            myCoursesListener = null;
        }
        for (ListenerRegistration listener : courseListeners.values()) {
            listener.remove();
        }
        courseListeners.clear();
        courses.clear();
    }

    private void confirmLogout() {
        new MaterialAlertDialogBuilder(this)
                .setMessage("로그아웃할까요?")
                .setPositiveButton("로그아웃", (dialog, which) -> logout())
                .setNegativeButton("취소", null)
                .show();
    }

    private void logout() {
        stopListening();  // 구독이 남아 있으면 권한 오류
        auth.signOut();
        Intent intent = new Intent(this, LoginActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
    }
}