package com.gyaut.app.question;

import com.google.firebase.Timestamp;
import com.google.firebase.firestore.DocumentSnapshot;

import java.util.List;

// 질문 하나 (courses/{과목}/questions/{질문})
public class Question {
    public String id;
    public String authorUid;
    public String content;
    public long createdAt;          // 올린 시간 (밀리초)
    public long week;
    public long likeCount;
    public List<String> likedUsers; // 나도 궁금해요를 누른 사람
    public boolean answered;        // 교탁 모드에서 답했어요를 눌렀는지

    public static Question from(DocumentSnapshot doc) {
        Question q = new Question();
        q.id = doc.getId();
        q.authorUid = doc.getString("authorUid");
        q.content = doc.getString("content");

        // 방금 올린 질문은 서버 시간이 아직 안 정해져서 예상 시간으로 받음
        Timestamp time = doc.getTimestamp("createdAt",
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE);
        q.createdAt = time != null ? time.toDate().getTime() : System.currentTimeMillis();

        Long week = doc.getLong("week");
        q.week = week != null ? week : 0;
        Long likes = doc.getLong("likeCount");
        q.likeCount = likes != null ? likes : 0;
        q.likedUsers = (List<String>) doc.get("likedUsers");
        q.answered = Boolean.TRUE.equals(doc.getBoolean("answered"));
        return q;
    }

    public boolean isMine(String uid) {
        return uid != null && uid.equals(authorUid);
    }

    public boolean likedBy(String uid) {
        return likedUsers != null && likedUsers.contains(uid);
    }
}
