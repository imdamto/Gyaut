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
import com.gyaut.app.databinding.ItemQuestionWeekBinding;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;

// 오늘의 질문은 올린 시각, 지난 질문은 주차별로 나눠서 날짜
public class QuestionAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    public interface OnLikeClickListener {
        void onLikeClick(Question question);
    }

    public interface OnMemoClickListener {
        void onMemoClick(Question question);
    }

    private static final SimpleDateFormat CLOCK = new SimpleDateFormat("HH:mm", Locale.KOREA);
    private static final SimpleDateFormat DATE = new SimpleDateFormat("M/d", Locale.KOREA);

    private static final int TYPE_WEEK = 0;
    private static final int TYPE_QUESTION = 1;

    private final List<Object> rows;  // Long(주차) 또는 Question
    private final Map<String, String> memos;  // 질문 id → 내 메모
    private final String uid;
    private final boolean past;
    private final boolean readOnly;  // 교수 화면
    private final OnLikeClickListener listener;
    private final OnMemoClickListener memoListener;
    private boolean ranked = true;

    public QuestionAdapter(List<Object> rows, Map<String, String> memos, String uid, boolean past,
                           boolean readOnly, OnLikeClickListener listener, OnMemoClickListener memoListener) {
        this.rows = rows;
        this.memos = memos;
        this.uid = uid;
        this.past = past;
        this.readOnly = readOnly;
        this.listener = listener;
        this.memoListener = memoListener;
    }

    public void setRanked(boolean ranked) {
        this.ranked = ranked;
    }

    @Override
    public int getItemViewType(int position) {
        return rows.get(position) instanceof Long ? TYPE_WEEK : TYPE_QUESTION;
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        LayoutInflater inflater = LayoutInflater.from(parent.getContext());
        if (viewType == TYPE_WEEK) {
            return new WeekViewHolder(ItemQuestionWeekBinding.inflate(inflater, parent, false));
        }
        return new QuestionViewHolder(ItemQuestionBinding.inflate(inflater, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        Object row = rows.get(position);
        if (holder instanceof WeekViewHolder) {
            ((WeekViewHolder) holder).binding.getRoot().setText(row + "주차");
        } else {
            ((QuestionViewHolder) holder).bind((Question) row, rankAt(position));
        }
    }

    @Override
    public int getItemCount() {
        return rows.size();
    }

    // 순위는 주차마다 1부터
    private int rankAt(int position) {
        int rank = 1;
        for (int i = position - 1; i >= 0 && rows.get(i) instanceof Question; i--) {
            rank++;
        }
        return rank;
    }

    // "10:47 · 3분 전", 한 시간이 넘으면 시각만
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

    static class WeekViewHolder extends RecyclerView.ViewHolder {
        private final ItemQuestionWeekBinding binding;

        WeekViewHolder(ItemQuestionWeekBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }
    }

    class QuestionViewHolder extends RecyclerView.ViewHolder {
        private final ItemQuestionBinding binding;

        QuestionViewHolder(ItemQuestionBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }

        void bind(Question question, int rank) {
            Context context = binding.getRoot().getContext();

            binding.tvRank.setVisibility(ranked ? View.VISIBLE : View.GONE);
            binding.tvRank.setText(String.valueOf(rank));
            binding.tvContent.setText(question.content);
            String time = past ? DATE.format(new Date(question.createdAt)) : timeText(question.createdAt);
            binding.tvMeta.setText(question.isMine(uid) ? time + " · 내 질문" : time);
            binding.tvAnswered.setVisibility(question.answered ? View.VISIBLE : View.GONE);

            // 메모가 있으면 메모 칸을 눌러 고치고, 없으면 메모 버튼
            String memo = memos.get(question.id);
            binding.layoutMemo.setVisibility(memo != null ? View.VISIBLE : View.GONE);
            binding.tvMemo.setText(memo);
            binding.layoutMemo.setOnClickListener(v -> memoListener.onMemoClick(question));
            binding.btnMemo.setVisibility(readOnly || memo != null ? View.GONE : View.VISIBLE);
            binding.btnMemo.setOnClickListener(v -> memoListener.onMemoClick(question));

            // 공감 버튼은 남의 질문에만
            if (readOnly || question.isMine(uid)) {
                binding.btnLike.setVisibility(View.GONE);
                binding.tvLikes.setVisibility(View.VISIBLE);
                binding.tvLikes.setText("궁금해요 " + question.likeCount);
                return;
            }

            boolean liked = question.likedBy(uid);
            int yellow = context.getColor(R.color.primary);
            binding.tvLikes.setVisibility(View.GONE);
            binding.btnLike.setVisibility(View.VISIBLE);
            binding.btnLike.setText("나도 궁금해요 " + question.likeCount);
            binding.btnLike.setBackgroundTintList(ColorStateList.valueOf(liked ? yellow : Color.TRANSPARENT));
            binding.btnLike.setStrokeColor(ColorStateList.valueOf(liked ? yellow : context.getColor(R.color.line)));
            binding.btnLike.setTextColor(context.getColor(liked ? R.color.onPrimary : R.color.text2));
            binding.btnLike.setOnClickListener(v -> listener.onLikeClick(question));
        }
    }
}
