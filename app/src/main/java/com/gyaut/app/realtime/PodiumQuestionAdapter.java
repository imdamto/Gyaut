package com.gyaut.app.realtime;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;
import android.widget.PopupMenu;
import com.gyaut.app.databinding.ItemPodiumQuestionBinding;

import java.util.List;

// 교탁모드 질문 목록 어댑터
public class PodiumQuestionAdapter extends RecyclerView.Adapter<PodiumQuestionAdapter.QuestionViewHolder> {

    private List<PodiumQuestion> questions;
    private OnAnsweredListener answeredListener;
    // 더보기 메뉴의 선택 결과를 Activity에 전달하는 리스너
    private OnQuestionActionListener actionListener;
    // 답변 완료 눌렀을 때 할 일 (화면에서 정해서 넘겨줌)
    public interface OnAnsweredListener {
        void onAnswered(PodiumQuestion question);
    }

    // 질문 관리 메뉴별 콜백 정의
    public interface OnQuestionActionListener {
        void onHideClick(PodiumQuestion question);
        void onWarningClick(PodiumQuestion question);
        void onDeleteClick(PodiumQuestion question);
        void onAnswerClick(PodiumQuestion question);
    }

    public PodiumQuestionAdapter(
            List<PodiumQuestion> questions,
            OnAnsweredListener answeredListener,
            OnQuestionActionListener actionListener) {

        this.questions = questions;
        this.answeredListener = answeredListener;
        this.actionListener = actionListener;
    }

    // 카드 한 장 만들기
    @NonNull
    @Override
    public QuestionViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        ItemPodiumQuestionBinding binding = ItemPodiumQuestionBinding.inflate(
                LayoutInflater.from(parent.getContext()), parent, false);
        return new QuestionViewHolder(binding);
    }

    // position번째 질문 내용을 카드에 넣기
    @Override
    public void onBindViewHolder(@NonNull QuestionViewHolder holder, int position) {
        holder.bind(questions.get(position));
    }

    @Override
    public int getItemCount() {
        return questions.size();
    }

    // 카드 한 장 (item_podium_question.xml)
    class QuestionViewHolder extends RecyclerView.ViewHolder {
        ItemPodiumQuestionBinding binding;

        QuestionViewHolder(ItemPodiumQuestionBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }

        void bind(PodiumQuestion question) {
            // 숨김 질문은 교수 화면에서 별도 문구로 구분
            if ("hidden".equals(question.status)) {
                binding.tvContent.setText(
                        "[숨김 처리된 질문]\n" + question.content);
            } else {
                binding.tvContent.setText(question.content);
            }
            binding.tvLikes.setText("궁금해요 " + question.likeCount);

            // 언제 올라왔는지 (1시간 넘으면 시간, 하루 넘으면 일로)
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

            // 숨긴 질문은 더 흐리게, 답변한 질문은 흐리게 (더보기는 그대로)
            boolean hidden = "hidden".equals(question.status);
            if (hidden) {
                binding.getRoot().setAlpha(0.35f);
            } else if (question.answered) {
                binding.getRoot().setAlpha(0.5f);
            } else {
                binding.getRoot().setAlpha(1f);
            }

            // 답변완료 버튼은 답변 안 했고 숨기지 않은 질문에만
            if (question.answered || hidden) {
                binding.btnAnswered.setVisibility(View.GONE);
            } else {
                binding.btnAnswered.setVisibility(View.VISIBLE);
            }

            // 답변 완료 누르면 화면한테 알려주기
            binding.btnAnswered.setOnClickListener(v -> answeredListener.onAnswered(question));
            // 더보기 버튼을 누르면 선택한 질문의 관리 메뉴 표시
            binding.btnMore.setOnClickListener(v -> {

                PopupMenu menu = new PopupMenu(v.getContext(), v);

                // 현재 공개 상태에 따라 숨김 또는 공개 메뉴 표시
                menu.getMenu().add(0, 1, 0,
                        "visible".equals(question.status)
                                ? "질문 숨김" : "질문 공개");

                // 이미 경고한 질문은 경고 완료로 표시하고 선택 비활성화
                menu.getMenu().add(0, 2, 1,
                                question.warned ? "경고 완료" : "경고 부여")
                        .setEnabled(!question.warned);

                // 질문 삭제 및 답변 작성 메뉴 추가
                menu.getMenu().add(0, 3, 2, "질문 삭제");

                menu.getMenu().add(0, 4, 3, "답변 작성");

                // 선택된 메뉴 ID에 따라 Activity의 콜백 호출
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

                        case 4:
                            actionListener.onAnswerClick(question);
                            return true;
                    }

                    return false;
                });

                menu.show();
            });
        }
    }
}