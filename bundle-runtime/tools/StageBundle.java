import com.nekolaska.artifact.BundleReader;
import java.io.IOException;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Map;

/** Only write the exact verified snapshot. Never trust filenames from a second directory walk. */
public final class StageBundle {
    public static void main(String[] args) throws IOException {
        Path source = Paths.get(args[0]).toRealPath();
        Path out = Paths.get(args[1]).toAbsolutePath().normalize();
        Files.createDirectories(out.getParent());
        if (!out.endsWith(Paths.get("build", "generated", "verified")) ||
                !out.getParent().toRealPath().equals(out.getParent()) ||
                Files.isSymbolicLink(out) || source.startsWith(out) || out.startsWith(source))
            throw new IOException("Invalid staging directory");
        Map<String, byte[]> assets = BundleReader.read(source);
        if (Files.exists(out)) Files.walkFileTree(out, new SimpleFileVisitor<Path>() {
            @Override public FileVisitResult visitFile(Path path, BasicFileAttributes attrs) throws IOException {
                Files.delete(path);
                return FileVisitResult.CONTINUE;
            }
            @Override public FileVisitResult postVisitDirectory(Path dir, IOException error) throws IOException {
                if (error != null) throw error;
                Files.delete(dir);
                return FileVisitResult.CONTINUE;
            }
        });
        for (Map.Entry<String, byte[]> entry : assets.entrySet()) {
            Path file = out.resolve(entry.getKey()).normalize();
            if (!file.startsWith(out)) throw new IOException("Invalid asset path");
            Files.createDirectories(file.getParent());
            Files.write(file, entry.getValue(), StandardOpenOption.CREATE_NEW);
        }
        System.out.println("Verified runtime assets: " + assets.keySet());
    }
}
