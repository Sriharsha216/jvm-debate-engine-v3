package io.jvmdebate.benchmark;

import com.google.gson.Gson;
import java.nio.file.*;
import java.util.*;

public final class DatasetLoader {

    public List<BenchmarkQuestion> load(Path path)
            throws Exception {

        var questions = new Gson().fromJson(
            Files.readString(path),
            BenchmarkQuestion[].class
        );

        if (questions == null || questions.length == 0) {
            throw new IllegalArgumentException(
                "Dataset is empty"
            );
        }

        Set<String> ids = new HashSet<>();

        for (var q : questions) {

            if (q == null
                    || q.id() == null
                    || q.id().isBlank()
                    || q.dataset() == null
                    || q.dataset().isBlank()
                    || q.question() == null
                    || q.question().isBlank()
                    || q.expectedAnswer() == null
                    || q.expectedAnswer().isBlank()
                    || q.answerType() == null
                    || !Set.of("NUMERIC", "CHOICE")
                        .contains(q.answerType())
                    || !ids.add(q.id())) {

                throw new IllegalArgumentException(
                    "Invalid or duplicate question"
                );
            }
        }

        return List.copyOf(Arrays.asList(questions));
    }
}