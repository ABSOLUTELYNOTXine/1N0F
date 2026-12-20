package dev.oneof.studio;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import java.nio.charset.StandardCharsets;

final class ProjectArchiveExporter {
    private ProjectArchiveExporter() {
    }

    static Path export(Path sourceDirectory, Path archiveFile, boolean replaceExisting) throws IOException {
        Path root = sourceDirectory.toRealPath();
        if (!Files.isDirectory(root)) {
            throw new IOException("The project folder does not exist.");
        }

        Path requestedTarget = archiveFile.toAbsolutePath().normalize();
        Path parent = requestedTarget.getParent();
        Path fileName = requestedTarget.getFileName();
        if (parent == null || fileName == null) {
            throw new IOException("Choose a ZIP file location.");
        }

        Files.createDirectories(parent);
        Path canonicalParent = parent.toRealPath();
        Path target = canonicalParent.resolve(fileName).normalize();
        if (target.startsWith(root)) {
            throw new IOException("The ZIP file must be saved outside the project folder.");
        }
        if (Files.isDirectory(target)) {
            throw new IOException("The selected ZIP destination is a folder.");
        }
        if (Files.exists(target) && !replaceExisting) {
            throw new FileAlreadyExistsException(target.toString());
        }

        Path temporaryArchive = Files.createTempFile(canonicalParent, ".1n0f-export-", ".tmp");
        boolean moved = false;
        try {
            writeArchive(root, temporaryArchive);
            moveArchive(temporaryArchive, target, replaceExisting);
            moved = true;
            return target;
        } finally {
            if (!moved) {
                Files.deleteIfExists(temporaryArchive);
            }
        }
    }

    private static void writeArchive(Path root, Path archive) throws IOException {
        String rootEntry = root.getFileName() == null ? "project" : root.getFileName().toString();
        try (OutputStream output = Files.newOutputStream(
                    archive, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING);
             ZipOutputStream zip = new ZipOutputStream(output, StandardCharsets.UTF_8)) {
            addDirectory(zip, rootEntry + "/", Files.getLastModifiedTime(root));

            Files.walkFileTree(root, new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult preVisitDirectory(Path directory, BasicFileAttributes attributes)
                        throws IOException {
                    if (attributes.isSymbolicLink()) {
                        return FileVisitResult.SKIP_SUBTREE;
                    }
                    if (!directory.equals(root)) {
                        String relative = root.relativize(directory).toString().replace('\\', '/');
                        addDirectory(zip, rootEntry + "/" + relative + "/", attributes.lastModifiedTime());
                    }
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) throws IOException {
                    if (!attributes.isRegularFile() || attributes.isSymbolicLink()) {
                        return FileVisitResult.CONTINUE;
                    }
                    String relative = root.relativize(file).toString().replace('\\', '/');
                    ZipEntry entry = new ZipEntry(rootEntry + "/" + relative);
                    entry.setTime(attributes.lastModifiedTime().toMillis());
                    zip.putNextEntry(entry);
                    Files.copy(file, zip);
                    zip.closeEntry();
                    return FileVisitResult.CONTINUE;
                }
            });
        }
    }

    private static void addDirectory(ZipOutputStream zip, String name, FileTime modified) throws IOException {
        ZipEntry entry = new ZipEntry(name);
        entry.setTime(modified.toMillis());
        zip.putNextEntry(entry);
        zip.closeEntry();
    }

    private static void moveArchive(Path temporary, Path target, boolean replaceExisting) throws IOException {
        if (replaceExisting) {
            try {
                Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException exception) {
                Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
            }
            return;
        }

        Files.createFile(target);
        boolean completed = false;
        try {
            try {
                Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException exception) {
                Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
            }
            completed = true;
        } finally {
            if (!completed) {
                Files.deleteIfExists(target);
            }
        }
    }
}
