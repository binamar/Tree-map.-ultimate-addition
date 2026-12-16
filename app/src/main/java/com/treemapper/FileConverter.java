package com.treemapper;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONTokener;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

public final class FileConverter {
    public enum Mode {
        TO_PLAIN_TEXT("تحويل إلى نص (.txt)"),
        AXML_TO_XML("فك Android Binary XML (AXML -> XML)"),
        EXTRACT_STRINGS("استخراج النصوص من ملف ثنائي/ألعاب (Strings)"),
        CSV_TO_JSON("CSV -> JSON"),
        JSON_TO_CSV("JSON -> CSV"),
        JSON_PRETTY("تنسيق JSON (Pretty)"),
        JSON_MINIFY("ضغط JSON (Minify)"),
        TO_BASE64("تشفير/ترميز إلى Base64"),
        FROM_BASE64("فك Base64 إلى نص/ملف"),
        TO_HEX_DUMP("عرض Hex Dump"),
        FROM_HEX("تحويل Hex إلى نص/بايتات"),
        UNICODE_UNESCAPE("فك \\uXXXX إلى نص عربي/UTF-8"),
        UNICODE_ESCAPE("تحويل UTF-8 إلى \\uXXXX"),
        URL_ENCODE("URL Encode"),
        URL_DECODE("URL Decode"),
        XOR_TRANSFORM("فك/تشفير XOR بمفتاح"),
        ROT13("ROT13"),
        GZIP_COMPRESS("ضغط Gzip (.gz)"),
        GZIP_DECOMPRESS("فك ضغط Gzip (.gz)");

        public final String label;

        Mode(String label) {
            this.label = label;
        }
    }

    public static final class ConversionOutput {
        public final byte[] rawBytes;
        public final String previewText;
        public final String suggestedExtension;
        public final String summary;

        public ConversionOutput(byte[] rawBytes, String previewText, String suggestedExtension, String summary) {
            this.rawBytes = rawBytes;
            this.previewText = previewText;
            this.suggestedExtension = suggestedExtension;
            this.summary = summary;
        }
    }

    private FileConverter() {}

    public static ConversionOutput convertBytes(byte[] input, String fileName, Mode mode, String keyParam) throws Exception {
        switch (mode) {
            case TO_PLAIN_TEXT: {
                if (looksLikeBinaryXml(input)) {
                    String xml = decodeBinaryXml(input);
                    byte[] out = xml.getBytes(StandardCharsets.UTF_8);
                    return new ConversionOutput(out, xml, "txt", "تم تحويل Binary XML إلى نص (" + SafUtils.fmtBytes(out.length) + ")");
                }
                String text = new String(input, StandardCharsets.UTF_8);
                return new ConversionOutput(input, text, "txt", "تم التحويل إلى نص (" + SafUtils.fmtBytes(input.length) + ")");
            }
            case AXML_TO_XML: {
                String xml = decodeBinaryXml(input);
                byte[] out = xml.getBytes(StandardCharsets.UTF_8);
                return new ConversionOutput(out, xml, "xml", "تم فك AXML بنجاح (" + SafUtils.fmtBytes(out.length) + ")");
            }
            case EXTRACT_STRINGS: {
                String extracted = extractPrintableStrings(input, 4);
                byte[] out = extracted.getBytes(StandardCharsets.UTF_8);
                return new ConversionOutput(out, extracted, "txt", "تم استخراج النصوص (" + SafUtils.fmtBytes(out.length) + ")");
            }
            case CSV_TO_JSON: {
                String json = csvToJson(new String(input, StandardCharsets.UTF_8));
                byte[] out = json.getBytes(StandardCharsets.UTF_8);
                return new ConversionOutput(out, json, "json", "تم التحويل من CSV إلى JSON");
            }
            case JSON_TO_CSV: {
                String csv = jsonToCsv(new String(input, StandardCharsets.UTF_8));
                byte[] out = csv.getBytes(StandardCharsets.UTF_8);
                return new ConversionOutput(out, csv, "csv", "تم التحويل من JSON إلى CSV");
            }
            case JSON_PRETTY: {
                String raw = new String(input, StandardCharsets.UTF_8).trim();
                Object tok = new JSONTokener(raw).nextValue();
                String pretty = tok instanceof JSONObject
                        ? ((JSONObject) tok).toString(2)
                        : tok instanceof JSONArray ? ((JSONArray) tok).toString(2) : raw;
                byte[] out = pretty.getBytes(StandardCharsets.UTF_8);
                return new ConversionOutput(out, pretty, "json", "تم تنسيق JSON");
            }
            case JSON_MINIFY: {
                String raw = new String(input, StandardCharsets.UTF_8).trim();
                Object tok = new JSONTokener(raw).nextValue();
                String min = tok instanceof JSONObject
                        ? ((JSONObject) tok).toString()
                        : tok instanceof JSONArray ? ((JSONArray) tok).toString() : raw;
                byte[] out = min.getBytes(StandardCharsets.UTF_8);
                return new ConversionOutput(out, min, "json", "تم ضغط JSON");
            }
            case TO_BASE64: {
                String b64 = Base64.encodeToString(input, Base64.NO_WRAP);
                byte[] out = b64.getBytes(StandardCharsets.UTF_8);
                return new ConversionOutput(out, b64, "txt", "تم الترميز إلى Base64 (" + SafUtils.fmtBytes(out.length) + ")");
            }
            case FROM_BASE64: {
                String clean = new String(input, StandardCharsets.UTF_8).replaceAll("\\s+", "");
                byte[] decoded = Base64.decode(clean, Base64.DEFAULT);
                String preview = isMostlyPrintable(decoded)
                        ? new String(decoded, StandardCharsets.UTF_8)
                        : "[Binary output: " + SafUtils.fmtBytes(decoded.length) + "]\n\n" + toHexDump(decoded, 16384);
                String ext = isMostlyPrintable(decoded) ? "txt" : "bin";
                return new ConversionOutput(decoded, preview, ext, "تم فك Base64 (" + SafUtils.fmtBytes(decoded.length) + ")");
            }
            case TO_HEX_DUMP: {
                String dump = toHexDump(input, input.length);
                byte[] out = dump.getBytes(StandardCharsets.UTF_8);
                return new ConversionOutput(out, dump, "txt", "تم إنشاء Hex Dump (" + SafUtils.fmtBytes(input.length) + ")");
            }
            case FROM_HEX: {
                byte[] decoded = fromHexString(new String(input, StandardCharsets.UTF_8));
                String preview = isMostlyPrintable(decoded)
                        ? new String(decoded, StandardCharsets.UTF_8)
                        : "[Binary output: " + SafUtils.fmtBytes(decoded.length) + "]\n\n" + toHexDump(decoded, 16384);
                return new ConversionOutput(decoded, preview, isMostlyPrintable(decoded) ? "txt" : "bin",
                        "تم التحويل من Hex (" + SafUtils.fmtBytes(decoded.length) + ")");
            }
            case UNICODE_UNESCAPE: {
                String unescaped = unescapeUnicode(new String(input, StandardCharsets.UTF_8));
                byte[] out = unescaped.getBytes(StandardCharsets.UTF_8);
                return new ConversionOutput(out, unescaped, "txt", "تم فك \\uXXXX إلى UTF-8");
            }
            case UNICODE_ESCAPE: {
                String escaped = escapeUnicode(new String(input, StandardCharsets.UTF_8));
                byte[] out = escaped.getBytes(StandardCharsets.UTF_8);
                return new ConversionOutput(out, escaped, "txt", "تم تحويل UTF-8 إلى \\uXXXX");
            }
            case URL_ENCODE: {
                String enc = URLEncoder.encode(new String(input, StandardCharsets.UTF_8), "UTF-8");
                byte[] out = enc.getBytes(StandardCharsets.UTF_8);
                return new ConversionOutput(out, enc, "txt", "تم تنفيذ URL Encode");
            }
            case URL_DECODE: {
                String dec = URLDecoder.decode(new String(input, StandardCharsets.UTF_8), "UTF-8");
                byte[] out = dec.getBytes(StandardCharsets.UTF_8);
                return new ConversionOutput(out, dec, "txt", "تم تنفيذ URL Decode");
            }
            case XOR_TRANSFORM: {
                byte[] key = parseXorKey(keyParam);
                byte[] out = new byte[input.length];
                for (int i = 0; i < input.length; i++) {
                    out[i] = (byte) (input[i] ^ key[i % key.length]);
                }
                String preview = isMostlyPrintable(out)
                        ? new String(out, StandardCharsets.UTF_8)
                        : "[Binary XOR output: " + SafUtils.fmtBytes(out.length) + "]\n\n" + toHexDump(out, 16384);
                return new ConversionOutput(out, preview, isMostlyPrintable(out) ? "txt" : "bin",
                        "تم تطبيق XOR على " + fileName);
            }
            case ROT13: {
                String rot = rot13(new String(input, StandardCharsets.UTF_8));
                byte[] out = rot.getBytes(StandardCharsets.UTF_8);
                return new ConversionOutput(out, rot, "txt", "تم تطبيق ROT13");
            }
            case GZIP_COMPRESS: {
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                try (GZIPOutputStream gz = new GZIPOutputStream(bo)) {
                    gz.write(input);
                }
                byte[] out = bo.toByteArray();
                return new ConversionOutput(out,
                        "[Gzip compressed: " + SafUtils.fmtBytes(input.length) + " -> " + SafUtils.fmtBytes(out.length) + "]\n\n"
                                + Base64.encodeToString(out, Base64.NO_WRAP),
                        "gz", "تم الضغط إلى Gzip (" + SafUtils.fmtBytes(out.length) + ")");
            }
            case GZIP_DECOMPRESS: {
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                try (GZIPInputStream gz = new GZIPInputStream(new ByteArrayInputStream(input))) {
                    byte[] buf = new byte[8192];
                    int n;
                    while ((n = gz.read(buf)) > 0) bo.write(buf, 0, n);
                }
                byte[] out = bo.toByteArray();
                String preview = isMostlyPrintable(out)
                        ? new String(out, StandardCharsets.UTF_8)
                        : "[Binary decompressed: " + SafUtils.fmtBytes(out.length) + "]\n\n" + toHexDump(out, 16384);
                return new ConversionOutput(out, preview, isMostlyPrintable(out) ? "txt" : "bin",
                        "تم فك ضغط Gzip (" + SafUtils.fmtBytes(out.length) + ")");
            }
        }
        throw new IllegalArgumentException("Unsupported mode");
    }

    public static String batchFolderToCombinedText(
            Context ctx,
            Uri treeUri,
            String filterExtCsv,
            Mode mode,
            String keyParam
    ) throws Exception {
        Set<String> allowedExts = parseExtensionsFilter(filterExtCsv);
        String rootDocId = DocumentsContract.getTreeDocumentId(treeUri);
        String rootName = SafUtils.getTreeRootName(treeUri);

        StringBuilder sb = new StringBuilder();
        sb.append("# TreeMapper Batch Convert: ").append(rootName)
                .append(" | Mode: ").append(mode.name()).append("\n\n");

        int[] counts = new int[]{0};
        walkBatch(ctx, treeUri, rootDocId, "", allowedExts, mode, keyParam, sb, counts);
        sb.append("\n# Total converted files: ").append(counts[0]).append("\n");
        return sb.toString();
    }

    public static int batchConvertIntoFolder(
            Context ctx,
            Uri sourceTreeUri,
            Uri destTreeUri,
            String filterExtCsv,
            Mode mode,
            String keyParam,
            String targetExtOverride
    ) throws Exception {
        Set<String> allowedExts = parseExtensionsFilter(filterExtCsv);
        String rootDocId = DocumentsContract.getTreeDocumentId(sourceTreeUri);
        int[] counts = new int[]{0};
        walkBatchWrite(ctx, sourceTreeUri, destTreeUri, rootDocId, "", allowedExts, mode, keyParam, targetExtOverride, counts);
        return counts[0];
    }

    private static void walkBatch(
            Context ctx,
            Uri treeUri,
            String docId,
            String relPrefix,
            Set<String> allowedExts,
            Mode mode,
            String keyParam,
            StringBuilder out,
            int[] count
    ) {
        ContentResolver cr = ctx.getContentResolver();
        List<String[]> items = queryChildren(cr, treeUri, docId);
        for (String[] it : items) {
            String childId = it[0];
            String name = it[1];
            String mime = it[2];
            if (DocumentsContract.Document.MIME_TYPE_DIR.equals(mime)) {
                if (".git".equals(name) || "node_modules".equals(name) || "build".equals(name)) continue;
                walkBatch(ctx, treeUri, childId, relPrefix + name + "/", allowedExts, mode, keyParam, out, count);
            } else {
                String ext = SafUtils.extensionOf(name);
                if (!allowedExts.isEmpty() && !allowedExts.contains(ext)) continue;
                if (out.length() > 8_000_000) return;
                try {
                    Uri docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, childId);
                    byte[] raw = SafUtils.readAllBytes(ctx, docUri);
                    ConversionOutput res = convertBytes(raw, name, mode, keyParam);
                    out.append("===== ").append(relPrefix).append(name).append(" =====\n")
                            .append(res.previewText).append("\n\n");
                    count[0]++;
                } catch (Exception e) {
                    out.append("===== ").append(relPrefix).append(name).append(" [error: ")
                            .append(e.getMessage()).append("] =====\n\n");
                }
            }
        }
    }

    private static void walkBatchWrite(
            Context ctx,
            Uri sourceTreeUri,
            Uri destTreeUri,
            String docId,
            String relPrefix,
            Set<String> allowedExts,
            Mode mode,
            String keyParam,
            String targetExtOverride,
            int[] count
    ) throws Exception {
        ContentResolver cr = ctx.getContentResolver();
        List<String[]> items = queryChildren(cr, sourceTreeUri, docId);
        for (String[] it : items) {
            String childId = it[0];
            String name = it[1];
            String mime = it[2];
            if (DocumentsContract.Document.MIME_TYPE_DIR.equals(mime)) {
                if (".git".equals(name) || "node_modules".equals(name) || "build".equals(name)) continue;
                walkBatchWrite(ctx, sourceTreeUri, destTreeUri, childId, relPrefix + name + "/", allowedExts, mode, keyParam, targetExtOverride, count);
            } else {
                String ext = SafUtils.extensionOf(name);
                if (!allowedExts.isEmpty() && !allowedExts.contains(ext)) continue;
                Uri docUri = DocumentsContract.buildDocumentUriUsingTree(sourceTreeUri, childId);
                byte[] raw = SafUtils.readAllBytes(ctx, docUri);
                ConversionOutput res = convertBytes(raw, name, mode, keyParam);
                String outExt = (targetExtOverride != null && !targetExtOverride.trim().isEmpty())
                        ? targetExtOverride.trim().replace(".", "")
                        : res.suggestedExtension;
                String baseName = name.contains(".") ? name.substring(0, name.lastIndexOf('.')) : name;
                String outRel = relPrefix + baseName + "." + outExt;
                String outMime = "bin".equals(outExt) || "gz".equals(outExt)
                        ? "application/octet-stream"
                        : "text/plain";
                Uri outUri = SafUtils.createOrReplaceFile(cr, destTreeUri, outRel, outMime);
                SafUtils.writeAllBytes(ctx, outUri, res.rawBytes);
                count[0]++;
            }
        }
    }

    private static List<String[]> queryChildren(ContentResolver cr, Uri treeUri, String docId) {
        List<String[]> items = new ArrayList<>();
        Uri kids = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId);
        try (Cursor c = cr.query(kids, new String[]{
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE}, null, null, null)) {
            if (c != null) {
                while (c.moveToNext()) {
                    items.add(new String[]{c.getString(0), c.getString(1), c.getString(2)});
                }
            }
        } catch (Exception ignored) {
        }
        Collections.sort(items, (a, b) -> {
            boolean da = DocumentsContract.Document.MIME_TYPE_DIR.equals(a[2]);
            boolean db = DocumentsContract.Document.MIME_TYPE_DIR.equals(b[2]);
            if (da != db) return da ? -1 : 1;
            return a[1].compareToIgnoreCase(b[1]);
        });
        return items;
    }

    private static Set<String> parseExtensionsFilter(String csv) {
        Set<String> set = new HashSet<>();
        if (csv == null || csv.trim().isEmpty() || "*".equals(csv.trim())) return set;
        for (String part : csv.split("[,;\\s]+")) {
            String p = part.trim().toLowerCase(Locale.ROOT);
            if (p.startsWith(".")) p = p.substring(1);
            if (!p.isEmpty()) set.add(p);
        }
        return set;
    }

    private static byte[] parseXorKey(String keyParam) throws IOException {
        if (keyParam == null || keyParam.trim().isEmpty()) {
            throw new IOException("أدخل مفتاح XOR في حقل المفتاح (مثلاً: secret أو 0x5A)");
        }
        String k = keyParam.trim();
        if (k.startsWith("0x") || k.startsWith("0X")) {
            return fromHexString(k.substring(2));
        }
        return k.getBytes(StandardCharsets.UTF_8);
    }

    private static byte[] fromHexString(String raw) throws IOException {
        String clean = raw.replaceAll("[^0-9a-fA-F]", "");
        if (clean.length() % 2 != 0 || clean.isEmpty()) {
            throw new IOException("سلسلة Hex غير صالحة");
        }
        byte[] out = new byte[clean.length() / 2];
        for (int i = 0; i < out.length; i++) {
            out[i] = (byte) Integer.parseInt(clean.substring(i * 2, i * 2 + 2), 16);
        }
        return out;
    }

    private static String toHexDump(byte[] data, int maxLen) {
        int limit = Math.min(data.length, maxLen);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < limit; i += 16) {
            sb.append(String.format(Locale.US, "%08X  ", i));
            StringBuilder ascii = new StringBuilder();
            for (int j = 0; j < 16; j++) {
                if (i + j < limit) {
                    int v = data[i + j] & 0xFF;
                    sb.append(String.format(Locale.US, "%02X ", v));
                    ascii.append(v >= 32 && v < 127 ? (char) v : '.');
                } else {
                    sb.append("   ");
                }
                if (j == 7) sb.append(' ');
            }
            sb.append(" |").append(ascii).append("|\n");
        }
        if (data.length > maxLen) {
            sb.append("\n... (truncated at ").append(maxLen).append(" bytes)\n");
        }
        return sb.toString();
    }

    private static boolean isMostlyPrintable(byte[] bytes) {
        if (bytes.length == 0) return true;
        int sample = Math.min(bytes.length, 4096);
        int bad = 0;
        for (int i = 0; i < sample; i++) {
            int b = bytes[i] & 0xFF;
            if (b == 0 || (b < 0x09) || (b > 0x0D && b < 0x20)) {
                bad++;
            }
        }
        return bad <= sample * 0.05;
    }

    private static String extractPrintableStrings(byte[] data, int minLen) {
        StringBuilder out = new StringBuilder();
        StringBuilder cur = new StringBuilder();
        out.append("# === ASCII / UTF-8 Strings ===\n");
        for (byte b : data) {
            int v = b & 0xFF;
            if ((v >= 0x20 && v <= 0x7E) || v == '\t') {
                cur.append((char) v);
            } else {
                if (cur.length() >= minLen) {
                    out.append(cur).append('\n');
                }
                cur.setLength(0);
            }
        }
        if (cur.length() >= minLen) out.append(cur).append('\n');

        out.append("\n# === UTF-16LE Strings ===\n");
        cur.setLength(0);
        for (int i = 0; i + 1 < data.length; i += 2) {
            int lo = data[i] & 0xFF;
            int hi = data[i + 1] & 0xFF;
            char ch = (char) ((hi << 8) | lo);
            if ((ch >= 0x20 && ch <= 0x7E) || (ch >= 0x0600 && ch <= 0x06FF)) {
                cur.append(ch);
            } else {
                if (cur.length() >= minLen) {
                    out.append(cur).append('\n');
                }
                cur.setLength(0);
            }
        }
        if (cur.length() >= minLen) out.append(cur).append('\n');
        return out.toString();
    }

    private static String unescapeUnicode(String input) {
        StringBuilder sb = new StringBuilder(input.length());
        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);
            if (c == '\\' && i + 5 < input.length() && (input.charAt(i + 1) == 'u' || input.charAt(i + 1) == 'U')) {
                String hex = input.substring(i + 2, i + 6);
                try {
                    sb.append((char) Integer.parseInt(hex, 16));
                    i += 5;
                    continue;
                } catch (NumberFormatException ignored) {
                }
            }
            sb.append(c);
        }
        return sb.toString();
    }

    private static String escapeUnicode(String input) {
        StringBuilder sb = new StringBuilder(input.length());
        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);
            if (c > 0x7F) {
                sb.append(String.format(Locale.US, "\\u%04x", (int) c));
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    private static String rot13(String s) {
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= 'a' && c <= 'z') sb.append((char) ('a' + (c - 'a' + 13) % 26));
            else if (c >= 'A' && c <= 'Z') sb.append((char) ('A' + (c - 'A' + 13) % 26));
            else sb.append(c);
        }
        return sb.toString();
    }

    private static String csvToJson(String csv) throws Exception {
        List<List<String>> rows = parseCsvRows(csv);
        if (rows.isEmpty()) return "[]";
        List<String> headers = rows.get(0);
        JSONArray arr = new JSONArray();
        for (int r = 1; r < rows.size(); r++) {
            List<String> row = rows.get(r);
            JSONObject obj = new JSONObject();
            for (int c = 0; c < headers.size(); c++) {
                String val = c < row.size() ? row.get(c) : "";
                obj.put(headers.get(c), val);
            }
            arr.put(obj);
        }
        return arr.toString(2);
    }

    private static String jsonToCsv(String json) throws Exception {
        Object parsed = new JSONTokener(json.trim()).nextValue();
        JSONArray arr;
        if (parsed instanceof JSONArray) {
            arr = (JSONArray) parsed;
        } else if (parsed instanceof JSONObject) {
            arr = new JSONArray();
            arr.put(parsed);
        } else {
            throw new IOException("JSON يجب أن يكون مصفوفة أو كائن");
        }
        Set<String> cols = new LinkedHashSet<>();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o != null) {
                Iterator<String> keys = o.keys();
                while (keys.hasNext()) cols.add(keys.next());
            }
        }
        List<String> headers = new ArrayList<>(cols);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < headers.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append(csvEscape(headers.get(i)));
        }
        sb.append('\n');
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            for (int c = 0; c < headers.size(); c++) {
                if (c > 0) sb.append(',');
                String val = (o != null && o.has(headers.get(c))) ? String.valueOf(o.opt(headers.get(c))) : "";
                sb.append(csvEscape(val));
            }
            sb.append('\n');
        }
        return sb.toString();
    }

    private static String csvEscape(String v) {
        if (v.contains(",") || v.contains("\"") || v.contains("\n") || v.contains("\r")) {
            return "\"" + v.replace("\"", "\"\"") + "\"";
        }
        return v;
    }

    private static List<List<String>> parseCsvRows(String text) {
        List<List<String>> rows = new ArrayList<>();
        List<String> row = new ArrayList<>();
        StringBuilder cell = new StringBuilder();
        boolean inQuotes = false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < text.length() && text.charAt(i + 1) == '"') {
                        cell.append('"');
                        i++;
                    } else {
                        inQuotes = false;
                    }
                } else {
                    cell.append(c);
                }
            } else {
                if (c == '"') {
                    inQuotes = true;
                } else if (c == ',') {
                    row.add(cell.toString());
                    cell.setLength(0);
                } else if (c == '\n') {
                    row.add(cell.toString());
                    cell.setLength(0);
                    if (!(row.size() == 1 && row.get(0).isEmpty())) rows.add(row);
                    row = new ArrayList<>();
                } else if (c != '\r') {
                    cell.append(c);
                }
            }
        }
        if (cell.length() > 0 || !row.isEmpty()) {
            row.add(cell.toString());
            rows.add(row);
        }
        return rows;
    }

    private static boolean looksLikeBinaryXml(byte[] data) {
        if (data.length < 8) return false;
        ByteBuffer bb = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
        int type = bb.getShort(0) & 0xFFFF;
        return type == 0x0003;
    }

    private static String decodeBinaryXml(byte[] data) throws IOException {
        if (data.length < 8) throw new IOException("ملف AXML غير صالح");
        ByteBuffer bb = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
        int rootType = bb.getShort(0) & 0xFFFF;
        if (rootType != 0x0003) {
            throw new IOException("هذا الملف ليس Android Binary XML (AXML)");
        }
        int rootHeaderSize = bb.getShort(2) & 0xFFFF;
        int pos = rootHeaderSize;

        List<String> strings = Collections.emptyList();
        Map<String, String> nsPrefix = new HashMap<>();
        StringBuilder xml = new StringBuilder("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n");
        int indent = 0;

        while (pos + 8 <= data.length) {
            int chunkType = bb.getShort(pos) & 0xFFFF;
            int headerSize = bb.getShort(pos + 2) & 0xFFFF;
            int chunkSize = bb.getInt(pos + 4);
            if (chunkSize < 8 || pos + chunkSize > data.length) break;

            if (chunkType == 0x0001) {
                strings = parseStringPool(bb, pos);
            } else if (chunkType == 0x0100) {
                if (pos + 24 <= data.length) {
                    int prefixIdx = bb.getInt(pos + 16);
                    int uriIdx = bb.getInt(pos + 20);
                    String pfx = getStr(strings, prefixIdx);
                    String uri = getStr(strings, uriIdx);
                    if (!uri.isEmpty()) nsPrefix.put(uri, pfx);
                }
            } else if (chunkType == 0x0102) {
                if (pos + 36 <= data.length) {
                    int nsIdx = bb.getInt(pos + 16);
                    int nameIdx = bb.getInt(pos + 20);
                    int attrStart = bb.getShort(pos + 24) & 0xFFFF;
                    int attrSize = bb.getShort(pos + 26) & 0xFFFF;
                    int attrCount = bb.getShort(pos + 28) & 0xFFFF;
                    String tagName = qualify(nsPrefix, getStr(strings, nsIdx), getStr(strings, nameIdx));
                    appendIndent(xml, indent);
                    xml.append('<').append(tagName);
                    if (indent == 0 && !nsPrefix.isEmpty()) {
                        for (Map.Entry<String, String> e : nsPrefix.entrySet()) {
                            xml.append(" xmlns:").append(e.getValue()).append("=\"").append(escapeXml(e.getKey())).append('"');
                        }
                    }
                    int attrOff = pos + headerSize + (attrStart > 20 ? attrStart - 20 : 0);
                    if (attrOff < pos + 36) attrOff = pos + 36;
                    int stride = Math.max(20, attrSize);
                    for (int a = 0; a < attrCount && attrOff + 20 <= pos + chunkSize; a++) {
                        int aNs = bb.getInt(attrOff);
                        int aName = bb.getInt(attrOff + 4);
                        int aRaw = bb.getInt(attrOff + 8);
                        int aValType = (bb.getInt(attrOff + 12) >>> 24) & 0xFF;
                        int aValData = bb.getInt(attrOff + 16);
                        String attrName = qualify(nsPrefix, getStr(strings, aNs), getStr(strings, aName));
                        String attrVal = aRaw >= 0 ? getStr(strings, aRaw) : formatTypedValue(strings, aValType, aValData);
                        xml.append(' ').append(attrName).append("=\"").append(escapeXml(attrVal)).append('"');
                        attrOff += stride;
                    }
                    xml.append(">\n");
                    indent++;
                }
            } else if (chunkType == 0x0103) {
                if (pos + 24 <= data.length) {
                    indent = Math.max(0, indent - 1);
                    int nsIdx = bb.getInt(pos + 16);
                    int nameIdx = bb.getInt(pos + 20);
                    String tagName = qualify(nsPrefix, getStr(strings, nsIdx), getStr(strings, nameIdx));
                    appendIndent(xml, indent);
                    xml.append("</").append(tagName).append(">\n");
                }
            }
            pos += chunkSize;
        }
        return xml.toString();
    }

    private static List<String> parseStringPool(ByteBuffer bb, int pos) {
        int stringCount = bb.getInt(pos + 8);
        int flags = bb.getInt(pos + 16);
        int stringsStart = bb.getInt(pos + 20);
        boolean utf8 = (flags & 0x00000100) != 0;

        int offsetsBase = pos + 28;
        int poolDataBase = pos + stringsStart;
        List<String> list = new ArrayList<>(Math.max(0, stringCount));

        for (int i = 0; i < stringCount; i++) {
            int offPos = offsetsBase + i * 4;
            if (offPos + 4 > bb.limit()) break;
            int strOff = poolDataBase + bb.getInt(offPos);
            if (strOff < 0 || strOff >= bb.limit()) {
                list.add("");
                continue;
            }
            if (utf8) {
                int[] p = new int[]{strOff};
                readUtf8Len(bb, p);
                int byteLen = readUtf8Len(bb, p);
                int safeLen = Math.min(byteLen, bb.limit() - p[0]);
                byte[] buf = new byte[Math.max(0, safeLen)];
                for (int k = 0; k < safeLen; k++) buf[k] = bb.get(p[0] + k);
                list.add(new String(buf, StandardCharsets.UTF_8));
            } else {
                int p = strOff;
                if (p + 2 > bb.limit()) {
                    list.add("");
                    continue;
                }
                int charLen = bb.getShort(p) & 0xFFFF;
                p += 2;
                if ((charLen & 0x8000) != 0 && p + 2 <= bb.limit()) {
                    charLen = ((charLen & 0x7FFF) << 16) | (bb.getShort(p) & 0xFFFF);
                    p += 2;
                }
                StringBuilder sb = new StringBuilder();
                for (int k = 0; k < charLen && p + 2 <= bb.limit(); k++) {
                    sb.append((char) (bb.getShort(p) & 0xFFFF));
                    p += 2;
                }
                list.add(sb.toString());
            }
        }
        return list;
    }

    private static int readUtf8Len(ByteBuffer bb, int[] p) {
        if (p[0] >= bb.limit()) return 0;
        int b = bb.get(p[0]++) & 0xFF;
        if ((b & 0x80) != 0 && p[0] < bb.limit()) {
            b = ((b & 0x7F) << 8) | (bb.get(p[0]++) & 0xFF);
        }
        return b;
    }

    private static String getStr(List<String> list, int idx) {
        if (idx < 0 || idx >= list.size()) return "";
        String s = list.get(idx);
        return s != null ? s : "";
    }

    private static String qualify(Map<String, String> nsPrefix, String ns, String name) {
        if (ns == null || ns.isEmpty()) return name;
        String p = nsPrefix.get(ns);
        return (p != null && !p.isEmpty()) ? p + ":" + name : name;
    }

    private static String formatTypedValue(List<String> strings, int type, int data) {
        if (type == 0x03) return getStr(strings, data);
        if (type == 0x12) return data != 0 ? "true" : "false";
        if (type == 0x10) return String.valueOf(data);
        if (type == 0x01) return String.format(Locale.US, "@0x%08x", data);
        return String.format(Locale.US, "0x%08x", data);
    }

    private static void appendIndent(StringBuilder sb, int indent) {
        for (int i = 0; i < indent; i++) sb.append("  ");
    }

    private static String escapeXml(String s) {
        return s.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;");
    }
}
