package com.gyaut.app.question;

import com.google.firebase.Timestamp;
import java.util.List;
public class Question {

    public String id;
    public String authorUid;
    public String content;
    public Timestamp createdAt;
    public long likeCount;
    public String sessionId;
    public String status;
    public boolean warned = false;
    public String topic;
    public long week;
    public List<String> likedUsers;

    public String courseId;   // 질문이 작성된 강의 ID
    public String courseName; // 질문이 작성된 강의 이름
    public Question() {
    }
}