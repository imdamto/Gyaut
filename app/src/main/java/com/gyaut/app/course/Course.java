package com.gyaut.app.course;

import com.google.firebase.firestore.DocumentSnapshot;

import java.util.Calendar;
import java.util.List;
import java.util.Locale;

// courses/{courseId} 문서 하나
public class Course {
    public static final String DAYS = "월화수목금";
    private static final String WEEK = "일월화수목금토"; // Calendar.DAY_OF_WEEK 순서

    public String id;
    public String name;
    public String section;        // 분반. 입력 안 했으면 null
    public List<String> schedule; // 예: ["월 09:00-10:15", "수 10:30-11:45"]
    public String joinCode;
    public long studentCount;
    public String liveSessionId;  // 진행 중인 수업 ID. 수업 중이 아니면 null

    @SuppressWarnings("unchecked")
    public static Course from(DocumentSnapshot doc) {
        Course course = new Course();
        course.id = doc.getId();
        course.name = doc.getString("name");
        course.section = doc.getString("section");
        course.schedule = (List<String>) doc.get("schedule");
        course.joinCode = doc.getString("joinCode");
        Long count = doc.getLong("studentCount");
        course.studentCount = count == null ? 0 : count;
        course.liveSessionId = doc.getString("liveSessionId");
        return course;
    }

    // 예: "사용자인터페이스 (01분반)"
    public String titleText() {
        return section == null ? name : name + " (" + section + "분반)";
    }

    // 예: "월 09:00-10:15, 수 10:30-11:45 · 48명"
    public String infoText() {
        String students = studentCount + "명";
        if (schedule == null || schedule.isEmpty()) {
            return students;
        }
        return String.join(", ", schedule) + " · " + students;
    }

    // 지금 진행 중이거나 다음에 시작하는 수업의 시작 시각. 시간표가 없으면 Long.MAX_VALUE
    public long nextStartMillis(long now) {
        long next = Long.MAX_VALUE;
        if (schedule == null) {
            return next;
        }
        for (String item : schedule) {
            int day = dayOf(item);
            int start = startOf(item);
            int length = endOf(item) - start;
            // 오늘부터 하루씩 넘겨 보면서 그 요일을 찾음
            for (int d = 0; d <= 7; d++) {
                Calendar time = Calendar.getInstance();
                time.setTimeInMillis(now);
                time.add(Calendar.DAY_OF_MONTH, d);
                time.set(Calendar.HOUR_OF_DAY, start / 60);
                time.set(Calendar.MINUTE, start % 60);
                time.set(Calendar.SECOND, 0);
                time.set(Calendar.MILLISECOND, 0);

                boolean sameDay = time.get(Calendar.DAY_OF_WEEK) == Calendar.MONDAY + day;
                long startMillis = time.getTimeInMillis();
                if (sameDay && startMillis + length * 60_000L > now) {
                    next = Math.min(next, startMillis);
                    break;
                }
            }
        }
        return next;
    }

    // 시간표 한 칸 "수 10:30-11:45" 읽기: 요일(월=0), 시작·끝(자정부터 몇 분)
    public static int dayOf(String item) {
        return DAYS.indexOf(item.charAt(0));
    }

    public static int startOf(String item) {
        return minutesAt(item, 2);
    }

    public static int endOf(String item) {
        return item.length() >= 13 ? minutesAt(item, 8) : startOf(item);
    }

    private static int minutesAt(String item, int index) {
        int hour = Integer.parseInt(item.substring(index, index + 2));
        int minute = Integer.parseInt(item.substring(index + 3, index + 5));
        return hour * 60 + minute;
    }

    // 시간표 한 칸 만들기
    public static String scheduleItem(int day, int start, int length) {
        return DAYS.charAt(day) + " " + clock(start) + "-" + clock(start + length);
    }

    public static String clock(int minutes) {
        return String.format(Locale.KOREA, "%02d:%02d", minutes / 60, minutes % 60);
    }

    // "오늘 13:00", "내일 09:00", "수 10:30"
    public static String whenText(long millis) {
        Calendar now = Calendar.getInstance();
        Calendar time = Calendar.getInstance();
        time.setTimeInMillis(millis);

        int days = time.get(Calendar.DAY_OF_YEAR) - now.get(Calendar.DAY_OF_YEAR);
        String day;
        if (days == 0) {
            day = "오늘";
        } else if (days == 1) {
            day = "내일";
        } else {
            day = String.valueOf(WEEK.charAt(time.get(Calendar.DAY_OF_WEEK) - 1));
        }
        return day + " " + clock(time.get(Calendar.HOUR_OF_DAY) * 60 + time.get(Calendar.MINUTE));
    }
}
