package com.aquamc.aquaguard;

import java.io.BufferedWriter;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.List;

/**
 * Writes lines to dir/name through one open writer. Rotates when the file reaches maxBytes, keeping name.1 .. name.keep
 * (name.1 is the newest rotated copy).
 */
public final class FlagFileSink implements AsyncLog.Sink {

    private final File dir;
    private final String name;
    private final long maxBytes;
    private final int keep;
    private Writer writer;
    private long size;

    public FlagFileSink(File dir, String name, long maxBytes, int keep) {
        if (maxBytes < 1) throw new IllegalArgumentException("maxBytes");
        if (keep < 1) throw new IllegalArgumentException("keep");
        this.dir = dir;
        this.name = name;
        this.maxBytes = maxBytes;
        this.keep = keep;
    }

    @Override
    public synchronized void write(List<String> lines) throws IOException {
        for (String line : lines) {
            ensureOpen();
            if (size >= maxBytes) {
                rotate();
                ensureOpen();
            }
            writer.write(line);
            writer.write('\n');
            size += line.getBytes(StandardCharsets.UTF_8).length + 1L;
        }
        if (writer != null) writer.flush();
    }

    private void ensureOpen() throws IOException {
        if (writer != null) return;
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("cannot create " + dir);
        File f = new File(dir, name);
        size = f.exists() ? f.length() : 0;
        writer = new BufferedWriter(new OutputStreamWriter(new FileOutputStream(f, true), StandardCharsets.UTF_8));
    }

    private void rotate() throws IOException {
        close();
        File oldest = new File(dir, name + "." + keep);
        if (oldest.exists() && !oldest.delete()) throw new IOException("cannot delete " + oldest);
        for (int i = keep - 1; i >= 1; i--) {
            File f = new File(dir, name + "." + i);
            if (f.exists()) Files.move(f.toPath(), new File(dir, name + "." + (i + 1)).toPath(), StandardCopyOption.REPLACE_EXISTING);
        }
        File current = new File(dir, name);
        if (current.exists()) Files.move(current.toPath(), new File(dir, name + ".1").toPath(), StandardCopyOption.REPLACE_EXISTING);
        size = 0;
    }

    @Override
    public synchronized void close() throws IOException {
        if (writer != null) {
            writer.close();
            writer = null;
        }
    }
}
