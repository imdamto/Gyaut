package com.gyaut.app.question;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.gyaut.app.R;

import java.text.SimpleDateFormat;
import java.util.List;
import java.util.Locale;

public class QuestionHistoryAdapter extends
        RecyclerView.Adapter<QuestionHistoryAdapter.SessionViewHolder> {

    private final List<QuestionSession> sessionList;
    private final OnSessionClickListener listener;

    // 수업 회차 선택 시 실행할 기능
    public interface OnSessionClickListener {
        void onSessionClick(QuestionSession session);
    }

    public QuestionHistoryAdapter(
            List<QuestionSession> sessionList,
            OnSessionClickListener listener) {

        this.sessionList = sessionList;
        this.listener = listener;
    }

    @NonNull
    @Override
    public SessionViewHolder onCreateViewHolder(
            @NonNull ViewGroup parent, int viewType) {

        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_question_history, parent, false);

        return new SessionViewHolder(view);
    }

    @Override
    public void onBindViewHolder(
            @NonNull SessionViewHolder holder, int position) {

        QuestionSession session = sessionList.get(position);

        holder.textWeek.setText(session.week + "주차");

        holder.textTopic.setText(
                session.topic == null || session.topic.isEmpty()
                        ? "수업 주제 없음" : session.topic);

        // 수업 시작 날짜 표시
        if (session.startedAt != null) {
            SimpleDateFormat format =
                    new SimpleDateFormat("yyyy.MM.dd HH:mm", Locale.KOREA);

            holder.textDate.setText(
                    format.format(session.startedAt.toDate()));
        } else {
            holder.textDate.setText("날짜 정보 없음");
        }

        // 질문 보기 버튼
        holder.btnQuestions.setOnClickListener(v ->
                listener.onSessionClick(session));
    }

    @Override
    public int getItemCount() {
        return sessionList.size();
    }

    static class SessionViewHolder extends RecyclerView.ViewHolder {

        TextView textWeek;
        TextView textTopic;
        TextView textDate;
        Button btnQuestions;

        public SessionViewHolder(@NonNull View itemView) {
            super(itemView);

            textWeek = itemView.findViewById(R.id.textWeek);
            textTopic = itemView.findViewById(R.id.textTopic);
            textDate = itemView.findViewById(R.id.textDate);
            btnQuestions = itemView.findViewById(R.id.btnQuestions);
        }
    }
}