package com.gyaut.app.realtime;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;
import android.widget.PopupMenu;
import com.gyaut.app.common.QuestionStatus;
import com.gyaut.app.databinding.ItemPodiumQuestionBinding;

import java.util.List;

// 교탁 모드 질문 목록
public class PodiumQuestionAdapter extends RecyclerView.Adapter<PodiumQuestionAdapter.QuestionViewHolder> {

    private List<PodiumQuestion> questions;
    private OnAnsweredListener answeredListener;
    private OnQuestionActionListener actionListener;
    public interface OnAnsweredListener {
        void onAnswered(PodiumQuestion question);
    }

    // ⋮ 메뉴 (숨김, 경고, 삭제)
    public interface OnQuestionActionListener {
        void onHideClick(PodiumQuestion question);
        void onWarningClick(PodiumQuestion question);
        void onDeleteClick(PodiumQuestion question);
    }

    public PodiumQuestionAdapter(
            List<PodiumQuestion> questions,
            OnAnsweredListener answeredListener,
            OnQuestionActionListener actionListener) {

        this.questions = questions;
        this.answeredListener = answeredListener;
        this.actionListener = actionListener;
    }

    @NonNull
    @Override
    public QuestionViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        ItemPodiumQuestionBinding binding = ItemPodiumQuestionBinding.inflate(
                LayoutInflater.from(parent.getContext()), parent, false);
        return new QuestionViewHolder(binding);
    }

    @Override
    public void onBindViewHolder(@NonNull QuestionViewHolder holder, int position) {
        holder.bind(questions.get(position));
    }

    @Override
    public int getItemCount() {
        return questions.size();
    }

    class QuestionViewHolder extends RecyclerView.ViewHolder {
        ItemPodiumQuestionBinding binding;

        QuestionViewHolder(ItemPodiumQuestionBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }

        void bind(PodiumQuestion question) {
            if (QuestionStatus.HIDDEN.equals(question.status)) {
                binding.tvContent.setText(
                        "[숨김 처리된 질문]\n" + question.content);
            } else {
                binding.tvContent.setText(question.content);
            }
            binding.tvLikes.setText("궁금해요 " + question.likeCount);

            long minutes = (System.currentTimeMillis() - question.createdAt) / 60000;
            if (minutes < 1) {
                binding.tvTime.setText("방금");
            } else if (minutes < 60) {
                binding.tvTime.setText(minutes + "분 전");
            } else if (minutes < 60 * 24) {
                long hours = minutes / 60;
                long rest = minutes % 60;
                if (rest == 0) {
                    binding.tvTime.setText(hours + "시간 전");
                } else {
                    binding.tvTime.setText(hours + "시간 " + rest + "분 전");
                }
            } else {
                binding.tvTime.setText(minutes / (60 * 24) + "일 전");
            }

            // 숨긴 질문은 더 흐리게, 답변한 질문은 조금 흐리게
            boolean hidden = QuestionStatus.HIDDEN.equals(question.status);
            if (hidden) {
                binding.getRoot().setAlpha(0.35f);
            } else if (question.answered) {
                binding.getRoot().setAlpha(0.5f);
            } else {
                binding.getRoot().setAlpha(1f);
            }

            if (question.answered || hidden) {
                binding.btnAnswered.setVisibility(View.GONE);
            } else {
                binding.btnAnswered.setVisibility(View.VISIBLE);
            }

            binding.btnAnswered.setOnClickListener(v -> answeredListener.onAnswered(question));
            binding.btnMore.setOnClickListener(v -> {
                PopupMenu menu = new PopupMenu(v.getContext(), v);
                menu.getMenu().add(0, 1, 0,
                        QuestionStatus.VISIBLE.equals(question.status) ? "질문 숨김" : "질문 공개");
                menu.getMenu().add(0, 2, 1, question.warned ? "경고 완료" : "경고 부여")
                        .setEnabled(!question.warned);
                menu.getMenu().add(0, 3, 2, "질문 삭제");
                menu.setOnMenuItemClickListener(item -> {
                    switch (item.getItemId()) {
                        case 1:
                            actionListener.onHideClick(question);
                            return true;
                        case 2:
                            actionListener.onWarningClick(question);
                            return true;
                        case 3:
                            actionListener.onDeleteClick(question);
                            return true;
                    }
                    return false;
                });
                menu.show();
            });
        }
    }
}