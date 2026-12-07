package com.gyaut.app.question;

import android.content.Intent;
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

public class MyQuestionAdapter extends
        RecyclerView.Adapter<MyQuestionAdapter.QuestionViewHolder> {

    private List<Question> questionList;

    public MyQuestionAdapter(List<Question> questionList) {
        this.questionList = questionList;
    }

    // 질문 카드 화면 생성
    @NonNull
    @Override
    public QuestionViewHolder onCreateViewHolder(
            @NonNull ViewGroup parent, int viewType) {

        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_my_question, parent, false);

        return new QuestionViewHolder(view);
    }

    // 질문 데이터를 카드에 표시
    @Override
    public void onBindViewHolder(
            @NonNull QuestionViewHolder holder, int position) {

        Question question = questionList.get(position);

        holder.textCourseName.setText(question.courseName);

        // 주제 없으면 "수업 주제 : 없음"
        String topic = question.topic == null || question.topic.isEmpty()
                ? "없음" : question.topic;
        holder.textTopic.setText(
                question.week + "주차 · 수업 주제 : " + topic);

        holder.textContent.setText(question.content);

        holder.textLikeCount.setText(
                "나도 궁금해요 " + question.likeCount + "명");

        // 질문 공개 상태 표시
        holder.textStatus.setText(
                "hidden".equals(question.status)
                        ? "숨김 처리된 질문" : "공개");

        // 질문 작성 시간 표시
        if (question.createdAt != null) {

            SimpleDateFormat format = new SimpleDateFormat(
                    "yyyy.MM.dd HH:mm", Locale.KOREA);

            holder.textDate.setText(
                    format.format(question.createdAt.toDate()));

        } else {
            holder.textDate.setText("");
        }

        // 기존 답변 조회 Activity 연결
        holder.buttonAnswer.setOnClickListener(v -> {

            Intent intent = new Intent(
                    v.getContext(), AnswerViewActivity.class);

            intent.putExtra("courseId", question.courseId);
            intent.putExtra("questionId", question.id);

            v.getContext().startActivity(intent);
        });
    }

    @Override
    public int getItemCount() {
        return questionList.size();
    }

    // 질문 카드의 화면 요소 연결
    public static class QuestionViewHolder
            extends RecyclerView.ViewHolder {

        TextView textCourseName;
        TextView textTopic;
        TextView textContent;
        TextView textDate;
        TextView textLikeCount;
        TextView textStatus;

        Button buttonAnswer;

        public QuestionViewHolder(@NonNull View itemView) {
            super(itemView);

            textCourseName = itemView.findViewById(R.id.textCourseName);
            textTopic = itemView.findViewById(R.id.textTopic);
            textContent = itemView.findViewById(R.id.textContent);
            textDate = itemView.findViewById(R.id.textDate);
            textLikeCount = itemView.findViewById(R.id.textLikeCount);
            textStatus = itemView.findViewById(R.id.textStatus);

            buttonAnswer = itemView.findViewById(R.id.buttonAnswer);
        }
    }
}