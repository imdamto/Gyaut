package com.gyaut.app.question;

import com.google.firebase.Timestamp;

public class QuestionSession {

    public String id;           // 수업 회차 ID
    public long week;           // 수업 주차
    public String topic;        // 수업 주제
    public Timestamp startedAt; // 수업 시작 시간

    public QuestionSession() {
    }
}