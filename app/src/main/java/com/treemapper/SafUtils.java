package com.treemapper;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.provider.OpenableColumns;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

public final class SafUtils {
    private SafUtils() {}

    public static byte[] readAllBytes(Context ctx, Uri uri) throws IOException {
        try (InputStream is = ctx.getContentResolver().openInputStream(uri)) {
            if (is == null) throw new IOException("Cannot open input stream");
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = is.read(buf)) > 0) {
                bo.write(buf, 0, n);
            }
            return bo.toByteArray();
        }
    }

    public static String readUtf8(Context ctx, Uri uri) throws IOException {
        return new String(readAllBytes(ctx, uri), StandardCharsets.UTF_8);
    }

    public static void writeAllBytes(Context ctx, Uri uri, byte[] data) throws IOException {
        try (OutputStream os = ctx.getContentResolver().openOutputStream(uri)) {
            if (os == null) throw new IOException("Cannot open output stream");
            os.write(data);
            os.flush();
        }
    }

    public static void writeUtf8(Context ctx, Uri uri, String text) throws IOException {
        writeAllBytes(ctx, uri, text.getBytes(StandardCharsets.UTF_8));
    }

    public static String getDisplayName(Context ctx, Uri uri) {
        if (uri == null) return "file";
        try (Cursor c = ctx.getContentResolver().query(uri,
                new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                String name = c.getString(0);
                if (name != null && !name.isEmpty()) return name;
            }
        } catch (Exception ignored) {
        }
        String last = uri.getLastPathSegment();
        if (last == null) return "file";
        int slash = last.lastIndexOf('/');
        if (slash >= 0) last = last.substring(slash + 1);
        int colon = last.lastIndexOf(':');
        if (colon >= 0 && colon < last.length() - 1) last = last.substring(colon + 1);
        return last.isEmpty() ? "file" : last;
    }

    public static String getTreeRootName(Uri treeUri) {
        String rootId = DocumentsContract.getTreeDocumentId(treeUri);
        String name = rootId.substring(rootId.lastIndexOf(':') + 1);
        int slash = name.lastIndexOf('/');
        if (slash >= 0 && slash < name.length() - 1) {
            name = name.substring(slash + 1);
        }
        return name.isEmpty() ? "root" : name;
    }

    public static String findChildDocId(ContentResolver cr, Uri treeUri, String parentDocId, String targetName) {
        Uri childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId);
        try (Cursor c = cr.query(childrenUri, new String[]{
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME}, null, null, null)) {
            if (c == null) return null;
            while (c.moveToNext()) {
                if (targetName.equals(c.getString(1))) {
                    return c.getString(0);
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    public static String ensureDirectory(ContentResolver cr, Uri treeUri, String parentDocId, String dirName) throws IOException {
        String existing = findChildDocId(cr, treeUri, parentDocId, dirName);
        if (existing != null) return existing;
        Uri parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentDocId);
        Uri created = DocumentsContract.createDocument(cr, parentUri, DocumentsContract.Document.MIME_TYPE_DIR, dirName);
        if (created == null) throw new IOException("Failed to create directory: " + dirName);
        return DocumentsContract.getDocumentId(created);
    }

    public static Uri createOrReplaceFile(ContentResolver cr, Uri treeUri, String relativePath, String mimeType) throws IOException {
        String cleanPath = relativePath.replace('\\', '/');
        while (cleanPath.startsWith("/")) cleanPath = cleanPath.substring(1);
        String[] parts = cleanPath.split("/");
        String currentDocId = DocumentsContract.getTreeDocumentId(treeUri);
        for (int i = 0; i < parts.length - 1; i++) {
            String seg = parts[i].trim();
            if (seg.isEmpty() || ".".equals(seg) || "..".equals(seg)) continue;
            currentDocId = ensureDirectory(cr, treeUri, currentDocId, seg);
        }
        String fileName = parts[parts.length - 1].trim();
        if (fileName.isEmpty()) fileName = "file.bin";
        String existing = findChildDocId(cr, treeUri, currentDocId, fileName);
        if (existing != null) {
            return DocumentsContract.buildDocumentUriUsingTree(treeUri, existing);
        }
        Uri parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, currentDocId);
        Uri created = DocumentsContract.createDocument(cr, parentUri, mimeType, fileName);
        if (created == null) throw new IOException("Failed to create file: " + relativePath);
        return created;
    }

    public static String fmtBytes(long b) {
        if (b < 1024) return b + "B";
        if (b < 1024 * 1024) return (b / 1024) + "KB";
        return String.format(Locale.US, "%.1fMB", b / 1048576.0);
    }

    public static String extensionOf(String name) {
        int dot = name.lastIndexOf('.');
        if (dot >= 0 && dot < name.length() - 1) {
            return name.substring(dot + 1).toLowerCase(Locale.ROOT);
        }
        return "none";
    }
}
