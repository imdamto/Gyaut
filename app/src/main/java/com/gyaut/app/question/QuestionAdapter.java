package com.gyaut.app.question;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.gyaut.app.R;
import com.gyaut.app.databinding.ItemQuestionBinding;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

// 질문 목록 어댑터. 오늘의 질문은 올린 시각, 지난 질문은 주차와 날짜를 보여 줌
public class QuestionAdapter extends RecyclerView.Adapter<QuestionAdapter.QuestionViewHolder> {

    public interface OnLikeClickListener {
        void onLikeClick(Question question);
    }

    private static final SimpleDateFormat CLOCK = new SimpleDateFormat("HH:mm", Locale.KOREA);
    private static final SimpleDateFormat DATE = new SimpleDateFormat("M/d", Locale.KOREA);

    private final List<Question> questions;
    private final String uid;
    private final boolean past;      // 지난 질문 화면인지
    private final boolean readOnly;  // 교수 화면 (공감 버튼 없음)
    private final OnLikeClickListener listener;
    private boolean ranked = true;   // 공감순일 때만 순위 번호

    public QuestionAdapter(List<Question> questions, String uid, boolean past, boolean readOnly,
                           OnLikeClickListener listener) {
        this.questions = questions;
        this.uid = uid;
        this.past = past;
        this.readOnly = readOnly;
        this.listener = listener;
    }

    public void setRanked(boolean ranked) {
        this.ranked = ranked;
    }

    @NonNull
    @Override
    public QuestionViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        ItemQuestionBinding binding = ItemQuestionBinding.inflate(
                LayoutInflater.from(parent.getContext()), parent, false);
        return new QuestionViewHolder(binding);
    }

    @Override
    public void onBindViewHolder(@NonNull QuestionViewHolder holder, int position) {
        holder.bind(questions.get(position), position);
    }

    @Override
    public int getItemCount() {
        return questions.size();
    }

    // 오늘의 질문: "10:47 · 3분 전", 한 시간이 넘으면 시각만
    private static String timeText(long time) {
        long minutes = (System.currentTimeMillis() - time) / 60000;
        String clock = CLOCK.format(new Date(time));
        if (minutes < 1) {
            return clock + " · 방금";
        } else if (minutes < 60) {
            return clock + " · " + minutes + "분 전";
        }
        return clock;
    }

    class QuestionViewHolder extends RecyclerView.ViewHolder {
        private final ItemQuestionBinding binding;

        QuestionViewHolder(ItemQuestionBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }

        void bind(Question question, int position) {
            Context context = binding.getRoot().getContext();

            binding.tvRank.setVisibility(ranked ? View.VISIBLE : View.GONE);
            binding.tvRank.setText(String.valueOf(position + 1));
            binding.tvContent.setText(question.content);
            binding.tvMeta.setText(past
                    ? question.week + "주차 · " + DATE.format(new Date(question.createdAt))
                    : timeText(question.createdAt));
            binding.tvAnswered.setVisibility(question.answered ? View.VISIBLE : View.GONE);

            // 남의 질문에만 공감 버튼. 내 질문과 교수 화면은 숫자만
            if (readOnly || question.isMine(uid)) {
                binding.btnLike.setVisibility(View.GONE);
                binding.tvLikes.setVisibility(View.VISIBLE);
                binding.tvLikes.setText((question.isMine(uid) ? "내 질문 · " : "")
                        + "궁금해요 " + question.likeCount);
                return;
            }

            boolean liked = question.likedBy(uid);
            int yellow = context.getColor(R.color.primary);
            binding.tvLikes.setVisibility(View.GONE);
            binding.btnLike.setVisibility(View.VISIBLE);
            binding.btnLike.setText("나도 궁금해요 " + question.likeCount);
            // 누른 질문은 노랗게 채움
            binding.btnLike.setBackgroundTintList(ColorStateList.valueOf(liked ? yellow : Color.TRANSPARENT));
            binding.btnLike.setStrokeColor(ColorStateList.valueOf(liked ? yellow : context.getColor(R.color.line)));
            binding.btnLike.setTextColor(context.getColor(liked ? R.color.onPrimary : R.color.text2));
            binding.btnLike.setOnClickListener(v -> listener.onLikeClick(question));
        }
    }
}
