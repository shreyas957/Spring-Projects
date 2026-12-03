package com.example.batch.batch.tasklet;

import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.NonNull;
import org.springframework.batch.core.scope.context.ChunkContext;
import org.springframework.batch.core.step.StepContribution;
import org.springframework.batch.core.step.tasklet.Tasklet;
import org.springframework.batch.infrastructure.repeat.RepeatStatus;

/**
 * A {@link Tasklet} = "do one thing, then say FINISHED". Used for non-chunk work such as moving files.
 *
 * <p><b>LEARN:</b> a tasklet step runs inside ONE transaction; returning
 * {@link RepeatStatus#CONTINUABLE} makes the framework call {@code execute} again (new transaction).
 * File moves are not transactional - design steps so that re-running them is harmless.
 */
@Slf4j
public class FileMoveTasklet implements Tasklet {

    private final Path fromDir;
    private final Path toDir;
    private final String fileName;

    public FileMoveTasklet(Path fromDir, Path toDir, String fileName) {
        this.fromDir = fromDir;
        this.toDir = toDir;
        this.fileName = fileName;
    }

    @Override
    public RepeatStatus execute(@NonNull StepContribution contribution, @NonNull ChunkContext chunkContext) throws Exception {
        Path source = fromDir.resolve(fileName).toAbsolutePath().normalize();
        if (!Files.isRegularFile(source)) {
            throw new NoSuchFileException(source.toString(), null, "expected a regular input file");
        }

        Path destinationDir = toDir.toAbsolutePath().normalize();
        Files.createDirectories(destinationDir);
        Path target = Files.move(source, destinationDir.resolve(fileName),
                StandardCopyOption.REPLACE_EXISTING);
        log.info("Moved file to {}", target);
        return RepeatStatus.FINISHED;
    }
}
