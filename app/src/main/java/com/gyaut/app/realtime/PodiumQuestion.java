package com.gyaut.app.realtime;

// 교탁 모드 질문 카드 하나
public class PodiumQuestion {
    public String id;
    public String content;
    public long createdAt; // 올린 시각 (밀리초)
    public long likeCount;
    public boolean answered;
    public String authorUid; // 경고할 때 씀
    public String status;
    public boolean warned;
}
