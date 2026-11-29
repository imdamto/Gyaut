package com.gyaut.app.question;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.Button;
import com.google.firebase.auth.FirebaseAuth;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;
import com.gyaut.app.R;

import java.util.List;

public class QuestionAdapter extends
        RecyclerView.Adapter<QuestionAdapter.QuestionViewHolder> {

    // 질문 데이터 목록
    private List<Question> questionList;
    private boolean isProfessor;
    public QuestionAdapter(
            List<Question> questionList,
            OnQuestionClickListener listener,
            boolean isProfessor) {

        this.questionList = questionList;
        this.listener = listener;
        this.isProfessor = isProfessor;
    }
    public interface OnQuestionClickListener {
        default void onDeleteClick(Question question) {}
        default void onHideClick(Question question) {}
        default void onLikeClick(Question question) {
        }
        default void onWarningClick(Question question) {

        }
        default void onAnswerClick(Question question) {
        }
    }

    private OnQuestionClickListener listener;
    // 질문 하나의 화면 생성
    @NonNull
    @Override
    public QuestionViewHolder onCreateViewHolder(
            @NonNull ViewGroup parent, int viewType) {

        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_question, parent, false);

        return new QuestionViewHolder(view);
    }

    // 질문 데이터를 화면에 연결
    @Override
    public void onBindViewHolder(
            @NonNull QuestionViewHolder holder, int position) {

        Question question = questionList.get(position);

        holder.textContent.setText(question.content);

        holder.textTopic.setText(
                question.week + "주차 · " + question.topic);

        holder.textLikeCount.setText(
                "나도 궁금해요" + question.likeCount + "명");
        boolean isVisible = "visible".equals(question.status);
        holder.textStatus.setText(isVisible ? "공개" : "숨김");

        // 삭제 버튼 클릭
        if (isProfessor) {
            holder.buttonHide.setVisibility(View.VISIBLE);
            holder.buttonWarning.setVisibility(View.VISIBLE);
            holder.buttonDelete.setVisibility(View.VISIBLE);
            // 질문 상태에 따라 버튼 이름 변경
            holder.buttonHide.setText(isVisible ? "숨김" : "공개");

            holder.buttonWarning.setText(
                    question.warned ? "경고 완료" : "경고");

            holder.buttonWarning.setEnabled(!question.warned);
            holder.buttonDelete.setText("삭제");

            holder.buttonHide.setOnClickListener(
                    v -> listener.onHideClick(question));
            holder.buttonDelete.setOnClickListener(
                    v -> listener.onDeleteClick(question));
            holder.buttonWarning.setOnClickListener(
                    v -> listener.onWarningClick(question));
            holder.buttonAnswer.setText("답변 작성");
            holder.buttonLike.setVisibility(View.GONE);
        } else {

            // 교수용 버튼 숨기기
            holder.buttonHide.setVisibility(View.GONE);
            holder.buttonWarning.setVisibility(View.GONE);
            holder.buttonDelete.setVisibility(View.GONE);
            // 학생용 버튼 표시
            holder.buttonLike.setVisibility(View.VISIBLE);
            holder.buttonAnswer.setText("답변 보기");

            // 현재 로그인한 사용자와 질문 작성자의 UID 비교
            String uid = FirebaseAuth.getInstance().getUid();
            boolean isMyQuestion = uid != null
                    && uid.equals(question.authorUid);

            // 로그인한 학생이 다른 사람의 질문에만 공감할 수 있도록 버튼 설정
            holder.buttonLike.setEnabled(uid != null && !isMyQuestion);

            // 현재 사용자가 이미 공감한 질문인지 확인
            boolean isLiked =
                    uid != null &&
                            question.likedUsers != null &&
                            question.likedUsers.contains(uid);

            // 공감 여부에 따라 버튼 이름 변경
            // 본인 질문은 내 질문으로 표시하고 다른 질문은 공감 상태에 따라 문구 변경
            if (isMyQuestion) {
                holder.buttonLike.setText("내 질문");
            } else {
                holder.buttonLike.setText(
                        isLiked ? "궁금해요 취소" : "나도 궁금해요");
            }
            // 기존 공감 기능 연결
            holder.buttonLike.setOnClickListener(v -> {
                if (listener != null) {
                    listener.onLikeClick(question);
                }
            });
        }
        holder.buttonAnswer.setOnClickListener(v -> {
            if (listener != null) {
                listener.onAnswerClick(question);
            }
        });
    }

    // 전체 질문 개수 반환
    @Override
    public int getItemCount() {
        return questionList.size();
    }

    // item_question.xml의 요소 관리
    public static class QuestionViewHolder
            extends RecyclerView.ViewHolder {

        TextView textTopic;
        TextView textContent;
        TextView textLikeCount;
        TextView textStatus;

        Button buttonHide;
        Button buttonWarning;
        Button buttonDelete;
        Button buttonAnswer;
        Button buttonLike;
        public QuestionViewHolder(@NonNull View itemView) {
            super(itemView);

            textTopic = itemView.findViewById(R.id.textTopic);
            textContent = itemView.findViewById(R.id.textContent);
            textLikeCount = itemView.findViewById(R.id.textLikeCount);
            textStatus = itemView.findViewById(R.id.textStatus);

            buttonHide = itemView.findViewById(R.id.buttonHide);
            buttonWarning = itemView.findViewById(R.id.buttonWarning);
            buttonDelete = itemView.findViewById(R.id.buttonDelete);
            buttonAnswer = itemView.findViewById(R.id.buttonAnswer);
            buttonLike = itemView.findViewById(R.id.buttonLike);
        }
    }
}