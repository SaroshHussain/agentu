package com.agentu.quiz;

import java.time.Clock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.agentu.auth.ApiValidationException;
import com.agentu.common.persistence.LectureNotes;
import com.agentu.common.persistence.Quiz;
import com.agentu.common.persistence.QuizQuestion;
import com.agentu.common.sample.SampleIds;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.Tuple;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
class QuizLibrary implements QuizQuery {

    private static final Summary SAMPLE = new Summary(
            SampleIds.QUIZ, SampleIds.COURSE, SampleIds.NOTES, "Software Design Quiz", 1);

    private static final String OWNED_QUIZZES = """
            select q from Quiz q join fetch q.notes n join fetch n.material m join fetch m.course c
            where c.user.id = :owner
            """;

    private final EntityManager database;
    private final Clock clock;

    QuizLibrary(EntityManager database, Clock clock) {
        this.database = database;
        this.clock = clock;
    }

    @Override
    public List<Summary> list(UUID userId) {
        if (SampleIds.USER.equals(userId)) {
            return List.of(SAMPLE);
        }
        return listByCourse(userId, null);
    }

    public List<Summary> listByCourse(UUID userId, UUID courseId) {
        return database.createQuery("""
                select q.id as quizId, c.id as courseId, n.id as notesId, q.title as title,
                       count(question.id) as questionCount
                from Quiz q join q.notes n join n.material m join m.course c
                left join QuizQuestion question on question.quiz.id = q.id
                where c.user.id = :owner and (:course is null or c.id = :course)
                group by q.id, c.id, n.id, q.title, q.createdAt
                order by q.createdAt desc, q.id
                """, Tuple.class)
                .setParameter("owner", userId)
                .setParameter("course", courseId)
                .getResultList().stream()
                .map(row -> new Summary(row.get("quizId", UUID.class), row.get("courseId", UUID.class),
                        row.get("notesId", UUID.class), row.get("title", String.class),
                        Math.toIntExact(row.get("questionCount", Long.class))))
                .toList();
    }

    @Override
    public Optional<Summary> findById(UUID userId, UUID quizId) {
        if (SampleIds.USER.equals(userId)) {
            return Optional.of(SAMPLE).filter(quiz -> quiz.id().equals(quizId));
        }
        return findOwned(userId, quizId).map(quiz -> {
            int count = Math.toIntExact(database.createQuery(
                            "select count(q) from QuizQuestion q where q.quiz.id = :quizId", Long.class)
                    .setParameter("quizId", quizId).getSingleResult());
            var notes = quiz.getNotes();
            return new Summary(quizId, notes.getMaterial().getCourse().getId(), notes.getId(), quiz.getTitle(), count);
        });
    }

    public QuizDtos.QuizView get(UUID userId, UUID quizId) {
        return view(findOwned(userId, quizId).orElseThrow(QuizApiException::missingQuiz), questions(quizId));
    }

    public Optional<QuizDtos.QuizView> byNotes(UUID userId, UUID notesId) {
        return findByNotes(userId, notesId).map(quiz -> view(quiz, questions(quiz.getId())));
    }

    @Transactional
    public Saved save(UUID userId, UUID notesId, GeneratedQuiz generated) {
        var notes = database.createQuery("""
                select n from LectureNotes n where n.id = :id and n.material.course.user.id = :owner
                """, LectureNotes.class)
                .setParameter("id", notesId)
                .setParameter("owner", userId)
                .setLockMode(LockModeType.PESSIMISTIC_WRITE)
                .getSingleResultOrNull();
        if (notes == null) {
            throw QuizApiException.missingNotes();
        }

        var existing = byNotes(userId, notesId);
        if (existing.isPresent()) {
            return new Saved(existing.get(), false);
        }

        var quiz = new Quiz(notes, notes.getMaterial().getTitle(), clock.instant());
        database.persist(quiz);
        var questions = new ArrayList<QuizQuestion>();
        for (var question : generated.questions()) {
            var row = new QuizQuestion(quiz, questions.size() + 1, question.prompt(), question.options(),
                    question.correctOptionIndex(), question.explanation());
            database.persist(row);
            questions.add(row);
        }
        return new Saved(view(quiz, questions), true);
    }

    public QuizDtos.Score score(UUID userId, UUID quizId, List<QuizDtos.AnswerRequest> answers) {
        findOwned(userId, quizId).orElseThrow(QuizApiException::missingQuiz);
        var questions = questions(quizId);
        var selections = new HashMap<UUID, Integer>();
        for (var answer : answers) {
            if (selections.putIfAbsent(answer.questionId(), answer.optionIndex()) != null) {
                throw new ApiValidationException("Only one answer is allowed per question.");
            }
        }
        if (selections.size() != questions.size()) {
            throw new ApiValidationException("One answer is required for each quiz question.");
        }

        var feedback = new ArrayList<QuizDtos.Feedback>();
        int correctAnswers = 0;
        for (var question : questions) {
            Integer selected = selections.get(question.getId());
            if (selected == null || selected < 0 || selected >= question.getOptions().size()) {
                throw new ApiValidationException("Each answer must select an option for a question in this quiz.");
            }
            int correctIndex = question.getCorrectOptionIndex();
            boolean correct = selected == correctIndex;
            if (correct) {
                correctAnswers++;
            }
            feedback.add(new QuizDtos.Feedback(question.getId(), selected, correctIndex, correct,
                    question.getExplanation()));
        }
        return new QuizDtos.Score(correctAnswers, questions.size(), List.copyOf(feedback));
    }

    private Optional<Quiz> findOwned(UUID userId, UUID quizId) {
        return Optional.ofNullable(database.createQuery(OWNED_QUIZZES + " and q.id = :id", Quiz.class)
                .setParameter("owner", userId)
                .setParameter("id", quizId)
                .getSingleResultOrNull());
    }

    private Optional<Quiz> findByNotes(UUID userId, UUID notesId) {
        return Optional.ofNullable(database.createQuery(OWNED_QUIZZES + " and n.id = :id", Quiz.class)
                .setParameter("owner", userId)
                .setParameter("id", notesId)
                .getSingleResultOrNull());
    }

    private List<QuizQuestion> questions(UUID quizId) {
        return database.createQuery("""
                select q from QuizQuestion q where q.quiz.id = :quizId order by q.questionNumber
                """, QuizQuestion.class)
                .setParameter("quizId", quizId)
                .getResultList();
    }

    private QuizDtos.QuizView view(Quiz quiz, List<QuizQuestion> questions) {
        var notes = quiz.getNotes();
        var slots = questions.stream()
                .map(question -> new QuizDtos.QuestionView(question.getId(), question.getQuestionNumber(),
                        question.getPrompt(), question.getOptions()))
                .toList();
        return new QuizDtos.QuizView(quiz.getId(), notes.getMaterial().getCourse().getId(), notes.getId(),
                quiz.getTitle(), quiz.getCreatedAt(), slots);
    }

    record Saved(QuizDtos.QuizView quiz, boolean created) {
    }
}
