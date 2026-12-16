package com.treemapper;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.util.Base64;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

public final class ArchiveTextCodec {
    public enum PackMode {
        ZIP_BASE64("ضغط المجلد إلى ZIP ثم تحويله لنص AI (.txt)"),
        RAW_BASE64("حزم المجلد كملف Raw ثم تحويله لنص AI (.txt)"),
        AI_READABLE_BUNDLE("حزمة نصوص وكود مقروءة مباشرة للذكاء الاصطناعي (.txt)");

        public final String label;

        PackMode(String label) {
            this.label = label;
        }
    }

    public static final class PackResult {
        public final File archiveFile;
        public final File textOutputFile;
        public final String previewText;
        public final int fileCount;
        public final long rawBytesTotal;
        public final long archiveBytes;
        public final long textChars;

        public PackResult(File archiveFile, File textOutputFile, String previewText,
                          int fileCount, long rawBytesTotal, long archiveBytes, long textChars) {
            this.archiveFile = archiveFile;
            this.textOutputFile = textOutputFile;
            this.previewText = previewText;
            this.fileCount = fileCount;
            this.rawBytesTotal = rawBytesTotal;
            this.archiveBytes = archiveBytes;
            this.textChars = textChars;
        }
    }

    private static final Set<String> SKIP = new HashSet<>(Arrays.asList(
            ".git", "node_modules", "build", ".gradle", "__pycache__", ".idea", ".cxx", "dist"));

    private static final Set<String> TEXT_EXTS = new HashSet<>(Arrays.asList(
            "java", "kt", "kts", "smali", "c", "h", "cpp", "hpp", "cc", "cs", "py", "js", "ts",
            "tsx", "jsx", "xml", "json", "md", "txt", "sh", "bat", "gradle", "yml", "yaml",
            "html", "css", "cfg", "ini", "properties", "cmake", "rs", "go", "toml", "mk", "s",
            "sql", "csv", "lua", "gd", "plist", "po", "strings", "lang", "dart", "swift", "php", "rb"));

    private static final String BEGIN_PAYLOAD = "===== BEGIN_ARCHIVE_PAYLOAD =====";
    private static final String END_PAYLOAD = "===== END_ARCHIVE_PAYLOAD =====";

    private ArchiveTextCodec() {}

    private static final class EntryRef {
        final String docId;
        final String relPath;
        final long size;

        EntryRef(String docId, String relPath, long size) {
            this.docId = docId;
            this.relPath = relPath;
            this.size = size;
        }
    }

    public static PackResult packFolder(
            Context ctx,
            Uri treeUri,
            PackMode mode,
            boolean skipHeavy,
            boolean includeBinaryBase64InReadable
    ) throws Exception {
        String rootDocId = DocumentsContract.getTreeDocumentId(treeUri);
        String rootName = SafUtils.getTreeRootName(treeUri);

        List<EntryRef> entries = new ArrayList<>();
        collectFiles(ctx.getContentResolver(), treeUri, rootDocId, "", skipHeavy, entries);

        File archiveFile = new File(ctx.getCacheDir(),
                mode == PackMode.RAW_BASE64 ? "treemapper_folder.raw" : "treemapper_folder.zip");
        if (archiveFile.exists()) archiveFile.delete();

        File textFile = new File(ctx.getCacheDir(), "treemapper_folder_ai.txt");
        if (textFile.exists()) textFile.delete();

        long rawTotal = 0;
        for (EntryRef e : entries) rawTotal += e.size;

        if (mode == PackMode.AI_READABLE_BUNDLE) {
            long chars = writeReadableBundle(ctx, treeUri, rootName, entries, includeBinaryBase64InReadable, textFile);
            String preview = readPreview(textFile, 30000);
            return new PackResult(null, textFile, preview, entries.size(), rawTotal, 0, chars);
        }

        if (mode == PackMode.ZIP_BASE64) {
            buildZipArchive(ctx, treeUri, entries, archiveFile);
        } else {
            buildRawArchive(ctx, treeUri, entries, archiveFile);
        }

        long archiveLen = archiveFile.length();
        String sha256 = sha256Hex(archiveFile);
        String formatTag = mode == PackMode.ZIP_BASE64 ? "ZIP_BASE64" : "RAW_BASE64";

        try (BufferedOutputStream bos = new BufferedOutputStream(new FileOutputStream(textFile))) {
            StringBuilder hdr = new StringBuilder();
            hdr.append("# TREEMAPPER_ARCHIVE_V1\n");
            hdr.append("# FORMAT: ").append(formatTag).append('\n');
            hdr.append("# ROOT: ").append(rootName).append('\n');
            hdr.append("# FILES: ").append(entries.size())
                    .append(" | RAW_BYTES: ").append(rawTotal)
                    .append(" | ARCHIVE_BYTES: ").append(archiveLen).append('\n');
            hdr.append("# SHA256: ").append(sha256).append('\n');
            hdr.append("# INSTRUCTIONS_FOR_AI: Decode the base64 block below to recover the exact ")
                    .append(mode == PackMode.ZIP_BASE64 ? ".zip archive" : "TMRAW1 raw bundle")
                    .append(" of the folder.\n");
            hdr.append("# MANIFEST:\n");
            for (EntryRef e : entries) {
                hdr.append("#   ").append(e.relPath).append(" (").append(SafUtils.fmtBytes(e.size)).append(")\n");
            }
            hdr.append(BEGIN_PAYLOAD).append('\n');
            bos.write(hdr.toString().getBytes(StandardCharsets.UTF_8));

            writeWrappedBase64(archiveFile, bos);

            bos.write(("\n" + END_PAYLOAD + "\n").getBytes(StandardCharsets.UTF_8));
        }

        String preview = readPreview(textFile, 30000);
        return new PackResult(archiveFile, textFile, preview, entries.size(), rawTotal, archiveLen, textFile.length());
    }

    public static int unpackTextArchiveToFolder(Context ctx, Uri textUri, Uri destTreeUri) throws Exception {
        String content = SafUtils.readUtf8(ctx, textUri);
        int beginIdx = content.indexOf(BEGIN_PAYLOAD);
        int endIdx = content.indexOf(END_PAYLOAD);

        if (beginIdx >= 0 && endIdx > beginIdx) {
            String b64 = content.substring(beginIdx + BEGIN_PAYLOAD.length(), endIdx).replaceAll("\\s+", "");
            byte[] archiveBytes = Base64.decode(b64, Base64.DEFAULT);
            if (content.contains("FORMAT: RAW_BASE64") || startsWithMagic(archiveBytes, "TMRAW1")) {
                return extractRawBytesToFolder(ctx, archiveBytes, destTreeUri);
            }
            return extractZipBytesToFolder(ctx, archiveBytes, destTreeUri);
        }

        if (content.contains("# TREEMAPPER_READABLE_V1")) {
            return extractReadableBundleToFolder(ctx, content, destTreeUri);
        }

        throw new IOException("صيغة الملف النصي غير معروفة كحزمة TreeMapper");
    }

    public static byte[] extractArchiveBytesFromText(Context ctx, Uri textUri) throws Exception {
        String content = SafUtils.readUtf8(ctx, textUri);
        int beginIdx = content.indexOf(BEGIN_PAYLOAD);
        int endIdx = content.indexOf(END_PAYLOAD);
        if (beginIdx < 0 || endIdx <= beginIdx) {
            throw new IOException("لا يحتوي الملف على حاوية ZIP/RAW Base64");
        }
        String b64 = content.substring(beginIdx + BEGIN_PAYLOAD.length(), endIdx).replaceAll("\\s+", "");
        return Base64.decode(b64, Base64.DEFAULT);
    }

    private static void collectFiles(
            ContentResolver cr,
            Uri treeUri,
            String docId,
            String prefix,
            boolean skipHeavy,
            List<EntryRef> out
    ) {
        List<String[]> items = new ArrayList<>();
        Uri kids = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId);
        try (Cursor c = cr.query(kids, new String[]{
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_SIZE}, null, null, null)) {
            if (c == null) return;
            while (c.moveToNext()) {
                items.add(new String[]{
                        c.getString(0),
                        c.getString(1),
                        c.getString(2),
                        c.isNull(3) ? "0" : String.valueOf(c.getLong(3))
                });
            }
        } catch (Exception ignored) {
            return;
        }
        Collections.sort(items, (a, b) -> {
            boolean da = DocumentsContract.Document.MIME_TYPE_DIR.equals(a[2]);
            boolean db = DocumentsContract.Document.MIME_TYPE_DIR.equals(b[2]);
            if (da != db) return da ? -1 : 1;
            return a[1].compareToIgnoreCase(b[1]);
        });
        for (String[] it : items) {
            String name = it[1];
            if (DocumentsContract.Document.MIME_TYPE_DIR.equals(it[2])) {
                if (skipHeavy && SKIP.contains(name)) continue;
                collectFiles(cr, treeUri, it[0], prefix + name + "/", skipHeavy, out);
            } else {
                long sz = 0;
                try {
                    sz = Long.parseLong(it[3]);
                } catch (Exception ignored) {
                }
                out.add(new EntryRef(it[0], prefix + name, sz));
            }
        }
    }

    private static void buildZipArchive(Context ctx, Uri treeUri, List<EntryRef> entries, File outZip) throws IOException {
        byte[] buf = new byte[16384];
        try (ZipOutputStream zos = new ZipOutputStream(new BufferedOutputStream(new FileOutputStream(outZip)))) {
            zos.setLevel(6);
            for (EntryRef e : entries) {
                zos.putNextEntry(new ZipEntry(e.relPath));
                Uri uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, e.docId);
                try (InputStream is = ctx.getContentResolver().openInputStream(uri)) {
                    if (is != null) {
                        int n;
                        while ((n = is.read(buf)) > 0) {
                            zos.write(buf, 0, n);
                        }
                    }
                }
                zos.closeEntry();
            }
        }
    }

    private static void buildRawArchive(Context ctx, Uri treeUri, List<EntryRef> entries, File outRaw) throws IOException {
        try (DataOutputStream dos = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(outRaw)))) {
            dos.write("TMRAW1".getBytes(StandardCharsets.US_ASCII));
            dos.writeInt(entries.size());
            for (EntryRef e : entries) {
                Uri uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, e.docId);
                byte[] data = SafUtils.readAllBytes(ctx, uri);
                byte[] pathBytes = e.relPath.getBytes(StandardCharsets.UTF_8);
                dos.writeInt(pathBytes.length);
                dos.write(pathBytes);
                dos.writeInt(data.length);
                dos.write(data);
            }
        }
    }

    private static long writeReadableBundle(
            Context ctx,
            Uri treeUri,
            String rootName,
            List<EntryRef> entries,
            boolean includeBinaryBase64,
            File outFile
    ) throws IOException {
        long chars = 0;
        try (BufferedOutputStream bos = new BufferedOutputStream(new FileOutputStream(outFile))) {
            StringBuilder hdr = new StringBuilder();
            hdr.append("# TREEMAPPER_READABLE_V1\n");
            hdr.append("# ROOT: ").append(rootName).append(" | FILES: ").append(entries.size()).append("\n\n");
            for (EntryRef e : entries) {
                hdr.append("  ").append(e.relPath).append(" (").append(SafUtils.fmtBytes(e.size)).append(")\n");
            }
            hdr.append('\n');
            byte[] hb = hdr.toString().getBytes(StandardCharsets.UTF_8);
            bos.write(hb);
            chars += hdr.length();

            for (EntryRef e : entries) {
                Uri uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, e.docId);
                String ext = SafUtils.extensionOf(e.relPath);
                byte[] data = SafUtils.readAllBytes(ctx, uri);
                if (TEXT_EXTS.contains(ext) && e.size <= 512 * 1024L) {
                    String txt = new String(data, StandardCharsets.UTF_8);
                    String block = "===== FILE: " + e.relPath + " =====\n" + txt + "\n===== END_FILE =====\n\n";
                    bos.write(block.getBytes(StandardCharsets.UTF_8));
                    chars += block.length();
                } else if (includeBinaryBase64 && e.size <= 512 * 1024L) {
                    String b64 = Base64.encodeToString(data, Base64.NO_WRAP);
                    String block = "===== BINARY_BASE64: " + e.relPath + " =====\n" + b64 + "\n===== END_FILE =====\n\n";
                    bos.write(block.getBytes(StandardCharsets.UTF_8));
                    chars += block.length();
                }
            }
        }
        return chars;
    }

    private static int extractZipBytesToFolder(Context ctx, byte[] zipBytes, Uri destTreeUri) throws IOException {
        ContentResolver cr = ctx.getContentResolver();
        int count = 0;
        byte[] buf = new byte[16384];
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(zipBytes))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                if (entry.isDirectory()) {
                    zis.closeEntry();
                    continue;
                }
                String rel = sanitizeRelPath(entry.getName());
                if (rel.isEmpty()) {
                    zis.closeEntry();
                    continue;
                }
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                int n;
                while ((n = zis.read(buf)) > 0) bo.write(buf, 0, n);
                Uri outUri = SafUtils.createOrReplaceFile(cr, destTreeUri, rel, "application/octet-stream");
                SafUtils.writeAllBytes(ctx, outUri, bo.toByteArray());
                count++;
                zis.closeEntry();
            }
        }
        return count;
    }

    private static int extractRawBytesToFolder(Context ctx, byte[] rawBytes, Uri destTreeUri) throws IOException {
        ContentResolver cr = ctx.getContentResolver();
        try (DataInputStream dis = new DataInputStream(new ByteArrayInputStream(rawBytes))) {
            byte[] magic = new byte[6];
            dis.readFully(magic);
            if (!"TMRAW1".equals(new String(magic, StandardCharsets.US_ASCII))) {
                throw new IOException("صيغة TMRAW1 غير صالحة");
            }
            int total = dis.readInt();
            int count = 0;
            for (int i = 0; i < total; i++) {
                int pathLen = dis.readInt();
                byte[] pathBytes = new byte[pathLen];
                dis.readFully(pathBytes);
                String rel = sanitizeRelPath(new String(pathBytes, StandardCharsets.UTF_8));
                int dataLen = dis.readInt();
                byte[] data = new byte[dataLen];
                dis.readFully(data);
                if (!rel.isEmpty()) {
                    Uri outUri = SafUtils.createOrReplaceFile(cr, destTreeUri, rel, "application/octet-stream");
                    SafUtils.writeAllBytes(ctx, outUri, data);
                    count++;
                }
            }
            return count;
        }
    }

    private static int extractReadableBundleToFolder(Context ctx, String content, Uri destTreeUri) throws IOException {
        ContentResolver cr = ctx.getContentResolver();
        int count = 0;
        int pos = 0;
        while (pos < content.length()) {
            int textHdr = content.indexOf("===== FILE: ", pos);
            int binHdr = content.indexOf("===== BINARY_BASE64: ", pos);
            int nextHdr;
            boolean isBin;
            if (textHdr >= 0 && (binHdr < 0 || textHdr < binHdr)) {
                nextHdr = textHdr;
                isBin = false;
            } else if (binHdr >= 0) {
                nextHdr = binHdr;
                isBin = true;
            } else {
                break;
            }
            int lineEnd = content.indexOf(" =====\n", nextHdr);
            if (lineEnd < 0) break;
            String rel = sanitizeRelPath(content.substring(nextHdr + (isBin ? 21 : 12), lineEnd));
            int bodyStart = lineEnd + 7;
            int bodyEnd = content.indexOf("\n===== END_FILE =====", bodyStart);
            if (bodyEnd < 0) break;
            String body = content.substring(bodyStart, bodyEnd);
            byte[] bytes = isBin ? Base64.decode(body.replaceAll("\\s+", ""), Base64.DEFAULT)
                    : body.getBytes(StandardCharsets.UTF_8);
            if (!rel.isEmpty()) {
                Uri outUri = SafUtils.createOrReplaceFile(cr, destTreeUri, rel,
                        isBin ? "application/octet-stream" : "text/plain");
                SafUtils.writeAllBytes(ctx, outUri, bytes);
                count++;
            }
            pos = bodyEnd + 21;
        }
        return count;
    }

    private static String sanitizeRelPath(String raw) {
        String s = raw.replace('\\', '/').trim();
        while (s.startsWith("/")) s = s.substring(1);
        List<String> safe = new ArrayList<>();
        for (String seg : s.split("/")) {
            if (seg.isEmpty() || ".".equals(seg) || "..".equals(seg)) continue;
            safe.add(seg);
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < safe.size(); i++) {
            if (i > 0) sb.append('/');
            sb.append(safe.get(i));
        }
        return sb.toString();
    }

    private static boolean startsWithMagic(byte[] bytes, String magic) {
        if (bytes.length < magic.length()) return false;
        return magic.equals(new String(bytes, 0, magic.length(), StandardCharsets.US_ASCII));
    }

    private static void writeWrappedBase64(File file, BufferedOutputStream out) throws IOException {
        byte[] buf = new byte[57 * 64]; // Multiple of 3 bytes -> clean base64 chunks
        try (InputStream is = new BufferedInputStream(new FileInputStream(file))) {
            int n;
            while ((n = is.read(buf)) > 0) {
                String b64 = Base64.encodeToString(buf, 0, n, Base64.NO_WRAP);
                for (int i = 0; i < b64.length(); i += 76) {
                    int end = Math.min(b64.length(), i + 76);
                    out.write(b64.substring(i, end).getBytes(StandardCharsets.US_ASCII));
                    out.write('\n');
                }
            }
        }
    }

    private static String sha256Hex(File f) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        byte[] buf = new byte[16384];
        try (InputStream is = new FileInputStream(f)) {
            int n;
            while ((n = is.read(buf)) > 0) md.update(buf, 0, n);
        }
        byte[] digest = md.digest();
        StringBuilder sb = new StringBuilder();
        for (byte b : digest) sb.append(String.format(Locale.US, "%02x", b & 0xFF));
        return sb.toString();
    }

    public static String readPreview(File f, int maxChars) throws IOException {
        byte[] buf = new byte[Math.min((int) f.length(), maxChars * 3)];
        int read;
        try (InputStream is = new FileInputStream(f)) {
            read = is.read(buf);
        }
        if (read <= 0) return "";
        String s = new String(buf, 0, read, StandardCharsets.UTF_8);
        if (f.length() > buf.length || s.length() > maxChars) {
            String clipped = s.length() > maxChars ? s.substring(0, maxChars) : s;
            return clipped + "\n\n... (preview only, save the file to get everything)";
        }
        return s;
    }
}
