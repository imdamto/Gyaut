package com.gyaut.app.course;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.gyaut.app.databinding.ItemCourseBinding;

import java.util.ArrayList;
import java.util.List;

public class CourseAdapter extends RecyclerView.Adapter<CourseAdapter.CourseViewHolder> {

    private final List<Course> courses = new ArrayList<>();

    public interface OnCourseClickListener {
        void onCourseClick(Course course);
    }

    private final OnCourseClickListener listener;
    private boolean showSection;  // 교수만 분반까지

    public CourseAdapter(OnCourseClickListener listener) {
        this.listener = listener;
    }

    public void setShowSection(boolean showSection) {
        this.showSection = showSection;
        notifyDataSetChanged();
    }

    public void setCourses(List<Course> newCourses) {
        courses.clear();
        courses.addAll(newCourses);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public CourseViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        ItemCourseBinding binding = ItemCourseBinding.inflate(
                LayoutInflater.from(parent.getContext()), parent, false);
        return new CourseViewHolder(binding);
    }

    @Override
    public void onBindViewHolder(@NonNull CourseViewHolder holder, int position) {
        Course course = courses.get(position);
        holder.bind(course, showSection);
        holder.itemView.setOnClickListener(v -> listener.onCourseClick(course));
    }

    @Override
    public int getItemCount() {
        return courses.size();
    }

    static class CourseViewHolder extends RecyclerView.ViewHolder {
        private final ItemCourseBinding binding;

        CourseViewHolder(ItemCourseBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }

        void bind(Course course, boolean showSection) {
            binding.tvCourseName.setText(showSection ? course.titleText() : course.name);
            binding.tvCourseInfo.setText(course.infoText());
            binding.tvLive.setVisibility(course.liveSessionId != null ? View.VISIBLE : View.GONE);
        }
    }
}