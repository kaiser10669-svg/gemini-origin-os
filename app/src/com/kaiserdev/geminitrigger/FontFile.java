package com.kaiserdev.geminitrigger;

import java.io.*;

// Check the sfnt directory before handing a user-selected file to Android's font parser.
final class FontFile {
    static final int LIMIT = 16 * 1024 * 1024;

    static void copy(InputStream input, File file) throws IOException {
        if (input == null) throw new IOException("Missing input");
        int total = 0;
        try (FileOutputStream out = new FileOutputStream(file)) {
            byte[] buf = new byte[16384];
            int n;
            while ((n = input.read(buf)) != -1) {
                total += n;
                if (total > LIMIT || n == 0) throw new IOException("Invalid size");
                out.write(buf, 0, n);
            }
        }
        try (RandomAccessFile in = new RandomAccessFile(file, "r")) {
            int type = in.readInt();
            int tables = in.readUnsignedShort();
            if ((type != 0x00010000 && type != 0x4f54544f && type != 0x74727565)
                    || tables == 0 || tables > 4096 || 12 + tables * 16 > total) {
                throw new IOException("Expected TTF or OTF");
            }
            boolean head = false, cmap = false, maxp = false;
            in.seek(12);
            for (int i = 0; i < tables; i++) {
                int tag = in.readInt();
                in.readInt(); // checksum
                int offset = in.readInt(), length = in.readInt();
                if (offset < 12 + tables * 16 || length < 0 || offset > total - length) {
                    throw new IOException("Invalid font table");
                }
                head |= tag == 0x68656164 && length >= 54;
                cmap |= tag == 0x636d6170 && length >= 4;
                maxp |= tag == 0x6d617870 && length >= 6;
            }
            if (!head || !cmap || !maxp) throw new IOException("Missing font tables");
        }
    }
}
