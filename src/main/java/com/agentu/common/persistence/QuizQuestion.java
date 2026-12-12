package com.agentu.common.persistence;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Lob;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

@Entity
@Table(name = "quiz_questions", uniqueConstraints = @UniqueConstraint(columnNames = {"quiz_id", "question_number"}))
public class QuizQuestion extends PersistentEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "quiz_id", nullable = false)
    private Quiz quiz;

    @Column(name = "question_number", nullable = false)
    private int questionNumber;

    @Lob
    @Column(nullable = false)
    private String prompt;

    @ElementCollection
    @CollectionTable(name = "quiz_question_options", joinColumns = @JoinColumn(name = "question_id"))
    @OrderColumn(name = "option_index")
    @Column(name = "option_text", nullable = false, length = 2000)
    private List<String> options;

    @Column(nullable = false)
    private int correctOptionIndex;

    @Lob
    private String explanation;

    protected QuizQuestion() {
    }

    public QuizQuestion(
            Quiz quiz,
            int questionNumber,
            String prompt,
            List<String> options,
            int correctOptionIndex
    ) {
        this(quiz, questionNumber, prompt, options, correctOptionIndex, null);
    }

    public QuizQuestion(Quiz quiz, int questionNumber, String prompt, List<String> options,
                        int correctOptionIndex, String explanation) {
        if (questionNumber < 1 || options.size() < 2
                || correctOptionIndex < 0 || correctOptionIndex >= options.size()) {
            throw new IllegalArgumentException("Invalid question number, options, or correct option index");
        }
        this.quiz = Objects.requireNonNull(quiz, "quiz");
        this.questionNumber = questionNumber;
        this.prompt = Objects.requireNonNull(prompt, "prompt");
        this.options = new ArrayList<>(options);
        this.correctOptionIndex = correctOptionIndex;
        this.explanation = explanation;
    }

    public Quiz getQuiz() {
        return quiz;
    }

    public int getQuestionNumber() {
        return questionNumber;
    }

    public String getPrompt() {
        return prompt;
    }

    public List<String> getOptions() {
        return List.copyOf(options);
    }

    public int getCorrectOptionIndex() {
        return correctOptionIndex;
    }

    public String getExplanation() {
        return explanation;
    }
}
