package com.treemapper;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.DocumentsContract;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public class MainActivity extends Activity {
    static final int REQ_TREE_DIR = 1;
    static final int REQ_TREE_SAVE = 2;
    static final int REQ_OCR_PICK_FILE = 3;
    static final int REQ_OCR_SAVE_PDF = 4;
    static final int REQ_OCR_SAVE_TXT = 5;
    static final int REQ_OCR_IMPORT_TESS = 6;
    static final int REQ_CONV_PICK_FILE = 7;
    static final int REQ_CONV_PICK_DIR = 8;
    static final int REQ_CONV_SAVE_FILE = 9;
    static final int REQ_CONV_DEST_DIR = 10;
    static final int REQ_PACK_PICK_DIR = 11;
    static final int REQ_PACK_SAVE_TXT = 12;
    static final int REQ_PACK_SAVE_ARCHIVE = 13;
    static final int REQ_UNPACK_PICK_TXT = 14;
    static final int REQ_UNPACK_DEST_DIR = 15;
    static final int REQ_UNPACK_SAVE_ZIP = 16;

    static final int PREVIEW_CHARS = 30000;
    static final int MAX_CLIPBOARD_CHARS = 400000;
    static final long MAX_TOTAL_CHARS = 8000000L;

    private static final int COLOR_DEFAULT = Color.parseColor("#4A564F");
    private static final int COLOR_SUCCESS = Color.parseColor("#1F6B45");
    private static final int COLOR_ERROR = Color.parseColor("#A8261E");

    static final Set<String> SKIP = new HashSet<>(Arrays.asList(
            ".git", "node_modules", "build", ".gradle", "__pycache__", ".idea", ".cxx", "dist"));
    static final Set<String> TEXT = new HashSet<>(Arrays.asList(
            "java", "kt", "kts", "smali", "c", "h", "cpp", "hpp", "cc", "cs", "py", "js", "ts",
            "tsx", "jsx", "xml", "json", "md", "txt", "sh", "bat", "gradle", "yml", "yaml",
            "html", "css", "cfg", "ini", "properties", "cmake", "rs", "go", "toml", "mk", "s",
            "sql", "csv", "lua", "gd", "plist", "po", "strings", "lang", "dart", "swift", "php", "rb"));

    private final List<Button> tabButtons = new ArrayList<>();
    private final List<View> tabPages = new ArrayList<>();

    // Tab 1: Tree Mapper
    Uri treeUri;
    TextView treeStatus, treeOut;
    CheckBox cbSize, cbSkip, cbContent;
    EditText etDepth, etKb;
    Button btnTreeRun, btnTreeCopy, btnTreeSave, btnTreeClear;
    String treeResult = "", treeFolderName = "";
    int dirCount, fileCount;
    TextView treeTruncNote;

    // Tab 2: PDF OCR
    Uri ocrInputUri;
    String ocrInputMime = "";
    TextView ocrStatus, ocrOut;
    Spinner spOcrLang;
    CheckBox cbSearchablePdf;
    Button btnOcrRun, btnOcrSavePdf, btnOcrSaveTxt, btnOcrCopy;
    PdfOcrProcessor.OcrResult ocrResult;

    // Tab 3: File Converter
    Uri convFileUri, convDirUri;
    TextView convStatus, convOut;
    Spinner spConvMode;
    EditText etConvKey, etConvExt;
    Button btnConvRunFile, btnConvRunBatchTxt, btnConvRunBatchDir, btnConvSave, btnConvCopy;
    FileConverter.ConversionOutput convOutput;
    String convBatchCombined = "";

    // Tab 4: Folder <-> AI Text Archive
    Uri packDirUri, unpackTxtUri;
    TextView packStatus, packOut;
    Spinner spPackMode;
    CheckBox cbPackSkip, cbPackBinB64;
    Button btnPackRun, btnPackSaveTxt, btnPackSaveArchive, btnPackCopy;
    Button btnUnpackToFolder, btnUnpackToZip;
    ArchiveTextCodec.PackResult packResult;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        PdfOcrProcessor.ensurePdfBox(this);
        configureWindow();

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.setBackground(new UiTheme.PaperDrawable(this));

        root.addView(buildHeader());

        LinearLayout tabBar = new LinearLayout(this);
        tabBar.setOrientation(LinearLayout.HORIZONTAL);
        tabBar.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        tabBar.setPadding(dp(10), dp(12), dp(10), dp(4));

        String[] titles = {"الشجرة", "PDF OCR", "محوّل الملفات", "مجلد ⇄ نص"};
        for (int i = 0; i < titles.length; i++) {
            final int idx = i;
            Button tb = new Button(this);
            tb.setText(titles[i]);
            tb.setContentDescription("علامة تبويب: " + titles[i]);
            tb.setOnClickListener(v -> selectTab(idx));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.setMargins(dp(3), 0, dp(3), 0);
            tabBar.addView(tb, lp);
            tabButtons.add(tb);
        }
        root.addView(tabBar);

        FrameLayout contentHost = new FrameLayout(this);
        contentHost.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        tabPages.add(buildTreeTab());
        tabPages.add(buildOcrTab());
        tabPages.add(buildConverterTab());
        tabPages.add(buildArchiveTab());

        for (View page : tabPages) {
            FrameLayout.LayoutParams flp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            flp.setMargins(dp(12), dp(6), dp(12), dp(12));
            contentHost.addView(page, flp);
        }
        root.addView(contentHost, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        selectTab(0);
        setContentView(root);
    }

    private int dp(float v) {
        return UiTheme.dp(this, v);
    }

    private void configureWindow() {
        Window w = getWindow();
        w.setStatusBarColor(Color.parseColor("#2B1C11"));
        if (Build.VERSION.SDK_INT >= 27) {
            w.setNavigationBarColor(Color.parseColor("#EFE7D6"));
            w.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        } else {
            w.setNavigationBarColor(Color.parseColor("#2B1C11"));
        }
    }

    private View buildHeader() {
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(16), dp(14), dp(16), dp(20));
        header.setBackground(new UiTheme.WoodDrawable(this));

        UiTheme.EmblemView emblem = new UiTheme.EmblemView(this);
        header.addView(emblem, new LinearLayout.LayoutParams(dp(58), dp(58)));

        LinearLayout titleCol = new LinearLayout(this);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.setMarginStart(dp(12));
        header.addView(titleCol, tlp);

        TextView title = new TextView(this);
        title.setText("TreeMapper");
        title.setTextColor(Color.parseColor("#FBF1DE"));
        title.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 21f);
        title.setTypeface(Typeface.create("sans-serif-black", Typeface.NORMAL));
        title.setLetterSpacing(0.02f);
        title.setShadowLayer(dp(2), 0, dp(1), 0x99000000);
        title.setIncludeFontPadding(false);
        titleCol.addView(title);

        TextView sub = new TextView(this);
        sub.setText("Ultimate · خريطة المجلدات ونصوصها");
        sub.setTextColor(Color.parseColor("#E8D5B2"));
        sub.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 11.5f);
        sub.setPadding(0, dp(4), 0, 0);
        sub.setIncludeFontPadding(false);
        titleCol.addView(sub);

        TextView badge = new TextView(this);
        badge.setText("v2.1");
        badge.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 10f);
        badge.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        badge.setTextColor(Color.parseColor("#2B1B0C"));
        badge.setGravity(Gravity.CENTER);
        badge.setIncludeFontPadding(false);
        badge.setPadding(dp(9), dp(4), dp(9), dp(5));
        badge.setBackground(new UiTheme.BevelDrawable(dp(10),
                0xFFF2CE8A, 0xFFC98F3E, 0xFF96662A, dp(1), 70));
        badge.setElevation(dp(1));
        UiTheme.roundOutline(badge, 10);
        header.addView(badge);

        return header;
    }

    private void selectTab(int index) {
        for (int i = 0; i < tabPages.size(); i++) {
            boolean active = (i == index);
            tabPages.get(i).setVisibility(active ? View.VISIBLE : View.GONE);
            UiTheme.styleTab(tabButtons.get(i), this, active);
            tabButtons.get(i).setSelected(active);
        }
    }

    private View buildTreeTab() {
        LinearLayout col = makeTabContainer();

        Button pick = makePickButton("اختيار مجلد", UiTheme.ICON_FOLDER, v -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
            startActivityForResult(i, REQ_TREE_DIR);
        });
        pick.setContentDescription("اختيار مجلد من وحدة التخزين");
        col.addView(pick);

        treeStatus = makeStatus("لم يتم اختيار مجلد بعد", col);
        cbSize = check("إظهار حجم الملفات", true, col);
        cbSkip = check("تخطي المجلدات الثقيلة (.git, node_modules, build)", true, col);
        cbContent = check("تضمين محتوى الملفات النصية (بما فيها smali وملفات الألعاب)", false, col);

        etDepth = field("أقصى عمق للشجرة", "10", true, col);
        etKb = field("أقصى حجم للملف المضمّن (كيلوبايت)", "200", true, col);

        btnTreeRun = makePrimaryButton("إنشاء الشجرة", UiTheme.ICON_PLAY, v -> runTree());
        btnTreeRun.setContentDescription("إنشاء شجرة الملفات للمجلد المحدد");
        btnTreeRun.setEnabled(false);
        col.addView(btnTreeRun);

        btnTreeClear = makeGhostButton("إلغاء الاختيار", UiTheme.ICON_CLOSE, v -> clearTreeSelection());
        btnTreeClear.setContentDescription("إلغاء اختيار المجلد والبدء من جديد");
        btnTreeClear.setEnabled(false);
        col.addView(btnTreeClear);

        LinearLayout row = makeHorizontalRow();
        btnTreeCopy = makeRowButton("نسخ", UiTheme.ICON_COPY, row, v -> copyText(treeResult));
        btnTreeCopy.setContentDescription("نسخ معاينة شجرة الملفات إلى الحافظة");
        btnTreeSave = makeRowButton("حفظ كملف txt", UiTheme.ICON_SAVE, row, v -> createFileIntent("text/plain", treeSaveFileName(), REQ_TREE_SAVE));
        btnTreeSave.setContentDescription("حفظ شجرة الملفات كملف نصي");
        btnTreeCopy.setEnabled(false);
        btnTreeSave.setEnabled(false);
        col.addView(row);

        treeOut = makePreviewBox(col);

        TextView truncNote = new TextView(this);
        truncNote.setText("");
        truncNote.setTextColor(Color.parseColor("#7A4B12"));
        truncNote.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 12f);
        truncNote.setLineSpacing(dp(3), 1.05f);
        truncNote.setPadding(dp(11), dp(9), dp(11), dp(9));
        truncNote.setBackground(new UiTheme.BevelDrawable(dp(11),
                0xFFFFF3D8, 0xFFF6E2B8, 0xFFDDBE7E, dp(1), 20));
        truncNote.setVisibility(View.GONE);
        col.addView(truncNote);
        treeTruncNote = truncNote;

        return wrapScroll(col);
    }

    private View buildOcrTab() {
        LinearLayout col = makeTabContainer();

        LinearLayout pickRow = makeHorizontalRow();
        makeRowButton("اختيار PDF أو صورة", UiTheme.ICON_IMAGE, pickRow, v -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("*/*");
            i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"application/pdf", "image/*"});
            startActivityForResult(i, REQ_OCR_PICK_FILE);
        });
        makeRowButton("استيراد traineddata", pickRow, v -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("*/*");
            startActivityForResult(i, REQ_OCR_IMPORT_TESS);
        });
        col.addView(pickRow);

        ocrStatus = makeStatus("اختر ملف PDF مصوّر أو صورة لتحويله إلى PDF نصي مقروء للذكاء الاصطناعي", col);

        spOcrLang = makeSpinner(new String[]{
                "العربية + English (ara+eng)",
                "العربية فقط (ara)",
                "English Only (eng)"
        }, col);

        cbSearchablePdf = check("إنشاء ملف PDF نصي مطابق للشكل الأصلي (قابل للبحث والنسخ)", true, col);

        btnOcrRun = makePrimaryButton("تشغيل OCR وتحويل الملف", UiTheme.ICON_SCAN, v -> runOcr());
        btnOcrRun.setEnabled(false);
        col.addView(btnOcrRun);

        LinearLayout saveRow = makeHorizontalRow();
        btnOcrSavePdf = makeRowButton("حفظ PDF النصي", saveRow, v ->
                createFileIntent("application/pdf", "searchable_ocr.pdf", REQ_OCR_SAVE_PDF));
        btnOcrSaveTxt = makeRowButton("حفظ النص (.txt)", saveRow, v ->
                createFileIntent("text/plain", "ocr_extracted.txt", REQ_OCR_SAVE_TXT));
        btnOcrCopy = makeRowButton("نسخ النص", saveRow, v ->
                copyText(ocrResult != null ? ocrResult.extractedText : ""));
        btnOcrSavePdf.setEnabled(false);
        btnOcrSaveTxt.setEnabled(false);
        btnOcrCopy.setEnabled(false);
        col.addView(saveRow);

        ocrOut = makePreviewBox(col);
        return wrapScroll(col);
    }

    private View buildConverterTab() {
        LinearLayout col = makeTabContainer();

        LinearLayout pickRow = makeHorizontalRow();
        makeRowButton("اختيار ملف واحد", pickRow, v -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("*/*");
            startActivityForResult(i, REQ_CONV_PICK_FILE);
        });
        makeRowButton("اختيار مجلد (تحويل دفعي)", pickRow, v -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
            startActivityForResult(i, REQ_CONV_PICK_DIR);
        });
        col.addView(pickRow);

        convStatus = makeStatus("يدعم smali، Android Binary XML (AXML)، ملفات الألعاب الثنائية، Base64/Hex/XOR/Gzip/CSV/JSON", col);

        FileConverter.Mode[] modes = FileConverter.Mode.values();
        String[] modeLabels = new String[modes.length];
        for (int i = 0; i < modes.length; i++) modeLabels[i] = modes[i].label;
        spConvMode = makeSpinner(modeLabels, col);

        etConvKey = field("مفتاح XOR (أو امتدادات المجلد مثل: smali,xml,json — اتركه فارغاً للكل)", "", false, col);
        etConvExt = field("امتداد الحفظ المخصص (اختياري، مثل: txt أو xml أو json)", "", false, col);

        btnConvRunFile = makePrimaryButton("تحويل الملف المحدد", UiTheme.ICON_CONVERT, v -> runConvertSingleFile());
        btnConvRunFile.setEnabled(false);
        col.addView(btnConvRunFile);

        LinearLayout batchRow = makeHorizontalRow();
        btnConvRunBatchTxt = makeRowButton("دمج المجلد في .txt واحد", batchRow, v -> runConvertBatchCombined());
        btnConvRunBatchDir = makeRowButton("حفظ ملفات المجلد المحولة", batchRow, v -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
            startActivityForResult(i, REQ_CONV_DEST_DIR);
        });
        btnConvRunBatchTxt.setEnabled(false);
        btnConvRunBatchDir.setEnabled(false);
        col.addView(batchRow);

        LinearLayout outRow = makeHorizontalRow();
        btnConvCopy = makeRowButton("نسخ الناتج", UiTheme.ICON_COPY, outRow, v -> {
            String txt = convOutput != null ? convOutput.previewText : convBatchCombined;
            copyText(txt);
        });
        btnConvSave = makeRowButton("حفظ الناتج", UiTheme.ICON_SAVE, outRow, v -> {
            String ext = "txt";
            String custom = etConvExt.getText().toString().trim().replace(".", "");
            if (!custom.isEmpty()) ext = custom;
            else if (convOutput != null) ext = convOutput.suggestedExtension;
            String mime = ("bin".equals(ext) || "gz".equals(ext)) ? "application/octet-stream" : "text/plain";
            createFileIntent(mime, "converted." + ext, REQ_CONV_SAVE_FILE);
        });
        btnConvCopy.setEnabled(false);
        btnConvSave.setEnabled(false);
        col.addView(outRow);

        convOut = makePreviewBox(col);
        return wrapScroll(col);
    }

    private View buildArchiveTab() {
        LinearLayout col = makeTabContainer();

        Button pickDir = makePickButton("اختيار مجلد لضغطه وتحويله لنص AI", UiTheme.ICON_ARCHIVE, v -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
            startActivityForResult(i, REQ_PACK_PICK_DIR);
        });
        col.addView(pickDir);

        packStatus = makeStatus("حوّل أي مجلد إلى أرشيف ZIP أو Raw ثم إلى ملف .txt جاهز للقراءة والاستعادة بواسطة AI", col);

        ArchiveTextCodec.PackMode[] packModes = ArchiveTextCodec.PackMode.values();
        String[] labels = new String[packModes.length];
        for (int i = 0; i < packModes.length; i++) labels[i] = packModes[i].label;
        spPackMode = makeSpinner(labels, col);

        cbPackSkip = check("تخطي المجلدات الثقيلة (.git, node_modules, build)", true, col);
        cbPackBinB64 = check("تضمين الملفات الثنائية كـ Base64 في الوضع المقروء", false, col);

        btnPackRun = makePrimaryButton("ضغط وتحويل المجلد إلى نص", UiTheme.ICON_ARCHIVE, v -> runPackFolder());
        btnPackRun.setEnabled(false);
        col.addView(btnPackRun);

        LinearLayout saveRow = makeHorizontalRow();
        btnPackSaveTxt = makeRowButton("حفظ كملف .txt", saveRow, v ->
                createFileIntent("text/plain", "folder_ai_bundle.txt", REQ_PACK_SAVE_TXT));
        btnPackSaveArchive = makeRowButton("حفظ ZIP/Raw", saveRow, v -> {
            boolean isRaw = packResult != null && packResult.archiveFile != null
                    && packResult.archiveFile.getName().endsWith(".raw");
            createFileIntent(isRaw ? "application/octet-stream" : "application/zip",
                    isRaw ? "folder_bundle.raw" : "folder_bundle.zip", REQ_PACK_SAVE_ARCHIVE);
        });
        btnPackCopy = makeRowButton("نسخ النص", saveRow, v ->
                copyText(packResult != null ? packResult.previewText : ""));
        btnPackSaveTxt.setEnabled(false);
        btnPackSaveArchive.setEnabled(false);
        btnPackCopy.setEnabled(false);
        col.addView(saveRow);

        TextView divLabel = new TextView(this);
        divLabel.setText("استعادة وفك حزمة نصية (.txt) إلى مجلد أو ZIP:");
        divLabel.setPadding(dp(2), dp(20), dp(2), dp(6));
        UiTheme.styleCaption(divLabel);
        col.addView(divLabel);

        Button pickTxt = makePickButton("اختيار ملف .txt لاستعادته", UiTheme.ICON_TXT, v -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("text/plain");
            startActivityForResult(i, REQ_UNPACK_PICK_TXT);
        });
        col.addView(pickTxt);

        LinearLayout unpackRow = makeHorizontalRow();
        btnUnpackToFolder = makeRowButton("فك في مجلد", UiTheme.ICON_UNPACK, unpackRow, v -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
            startActivityForResult(i, REQ_UNPACK_DEST_DIR);
        });
        btnUnpackToZip = makeRowButton("حفظ كملف .zip", UiTheme.ICON_SAVE, unpackRow, v ->
                createFileIntent("application/zip", "restored_folder.zip", REQ_UNPACK_SAVE_ZIP));
        btnUnpackToFolder.setEnabled(false);
        btnUnpackToZip.setEnabled(false);
        col.addView(unpackRow);

        packOut = makePreviewBox(col);
        return wrapScroll(col);
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (res != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();

        switch (req) {
            case REQ_TREE_DIR:
                treeUri = uri;
                treeFolderName = SafUtils.getTreeRootName(uri);
                treeStatus.setText("المجلد: " + treeFolderName);
                btnTreeRun.setEnabled(true);
                btnTreeClear.setEnabled(true);
                break;
            case REQ_TREE_SAVE:
                saveStringToUri(treeResult, uri);
                break;
            case REQ_OCR_PICK_FILE:
                ocrInputUri = uri;
                ocrInputMime = getContentResolver().getType(uri);
                ocrStatus.setText("الملف: " + SafUtils.getDisplayName(this, uri));
                btnOcrRun.setEnabled(true);
                break;
            case REQ_OCR_SAVE_PDF:
                if (ocrResult != null && ocrResult.searchablePdfFile != null) {
                    saveFileToUriAsync(ocrResult.searchablePdfFile, uri, "تم حفظ ملف PDF النصي");
                }
                break;
            case REQ_OCR_SAVE_TXT:
                if (ocrResult != null) saveStringToUri(ocrResult.extractedText, uri);
                break;
            case REQ_OCR_IMPORT_TESS:
                importTessFile(uri);
                break;
            case REQ_CONV_PICK_FILE:
                convFileUri = uri;
                convStatus.setText("الملف: " + SafUtils.getDisplayName(this, uri));
                btnConvRunFile.setEnabled(true);
                break;
            case REQ_CONV_PICK_DIR:
                convDirUri = uri;
                convStatus.setText("المجلد: " + SafUtils.getTreeRootName(uri));
                btnConvRunBatchTxt.setEnabled(true);
                btnConvRunBatchDir.setEnabled(true);
                break;
            case REQ_CONV_SAVE_FILE:
                if (convOutput != null) {
                    saveBytesToUriAsync(convOutput.rawBytes, uri, "تم حفظ الملف المحوّل");
                } else if (!convBatchCombined.isEmpty()) {
                    saveStringToUri(convBatchCombined, uri);
                }
                break;
            case REQ_CONV_DEST_DIR:
                runConvertBatchIntoFolder(uri);
                break;
            case REQ_PACK_PICK_DIR:
                packDirUri = uri;
                packStatus.setText("المجلد: " + SafUtils.getTreeRootName(uri));
                btnPackRun.setEnabled(true);
                break;
            case REQ_PACK_SAVE_TXT:
                if (packResult != null && packResult.textOutputFile != null) {
                    saveFileToUriAsync(packResult.textOutputFile, uri, "تم حفظ ملف النص للذكاء الاصطناعي");
                }
                break;
            case REQ_PACK_SAVE_ARCHIVE:
                if (packResult != null && packResult.archiveFile != null) {
                    saveFileToUriAsync(packResult.archiveFile, uri, "تم حفظ الأرشيف");
                }
                break;
            case REQ_UNPACK_PICK_TXT:
                unpackTxtUri = uri;
                packStatus.setText("ملف الاستعادة: " + SafUtils.getDisplayName(this, uri));
                btnUnpackToFolder.setEnabled(true);
                btnUnpackToZip.setEnabled(true);
                break;
            case REQ_UNPACK_DEST_DIR:
                runUnpackToFolder(uri);
                break;
            case REQ_UNPACK_SAVE_ZIP:
                runUnpackToZip(uri);
                break;
        }
    }

    // ===== Tab 1 Logic (Original TreeMapper) =====
    void runTree() {
        final boolean size = cbSize.isChecked(), skip = cbSkip.isChecked(), content = cbContent.isChecked();
        final String depthStr = etDepth.getText().toString().trim();
        final String kbStr = etKb.getText().toString().trim();
        final int depth = num(etDepth, 10);
        final int maxKb = num(etKb, 200);
        if (depthStr.isEmpty() || depth <= 0) {
            showTreeError("أقصى عمق للشجرة يجب أن يكون عدداً أكبر من صفر");
            btnTreeRun.setEnabled(true);
            return;
        }
        if (kbStr.isEmpty() || maxKb <= 0) {
            showTreeError("أقصى حجم للملف يجب أن يكون عدداً أكبر من صفر");
            btnTreeRun.setEnabled(true);
            return;
        }
        btnTreeRun.setEnabled(false);
        treeTruncNote.setVisibility(View.GONE);
        treeStatus.setText("جارٍ العمل...");
        treeStatus.setTextColor(COLOR_DEFAULT);
        new Thread(() -> {
            dirCount = 0;
            fileCount = 0;
            StringBuilder sb = new StringBuilder();
            List<String[]> files = new ArrayList<>();
            String rootId = DocumentsContract.getTreeDocumentId(treeUri);
            String rootName = treeFolderName;
            if (rootName.isEmpty()) {
                rootName = rootId.substring(rootId.lastIndexOf(':') + 1);
                if (rootName.isEmpty()) rootName = "root";
            }
            sb.append(rootName).append("/ (dir)\n");
            walk(rootId, "", 1, depth, sb, "  ", files, size, skip);
            StringBuilder full = new StringBuilder();
            full.append("# Tree: ").append(rootName).append("  (dirs: ").append(dirCount)
                    .append(", files: ").append(fileCount).append(")\n\n").append(sb);
            if (content) {
                full.append("\n\n# ===== FILE CONTENTS =====\n");
                for (String[] f : files) {
                    if (full.length() > MAX_TOTAL_CHARS) {
                        full.append("\n[stopped: output size limit reached]\n");
                        break;
                    }
                    long sz = Long.parseLong(f[3]);
                    if (!TEXT.contains(f[2]) || sz > maxKb * 1024L) continue;
                    String txt = readText(f[0]);
                    if (txt == null) continue;
                    full.append("\n===== ").append(f[1]).append(" =====\n").append(txt).append("\n");
                }
            }
            treeResult = full.toString();
            boolean truncated = treeResult.length() > PREVIEW_CHARS;
            final String preview = truncated
                    ? treeResult.substring(0, PREVIEW_CHARS)
                    : treeResult;
            runOnUiThread(() -> {
                treeOut.setText(preview);
                if (truncated) {
                    treeTruncNote.setText("ملاحظة: المعاينة مقتطعة إلى أول " + PREVIEW_CHARS + " حرف. احفظ الملف للحصول على النص الكامل.");
                    treeTruncNote.setVisibility(View.VISIBLE);
                } else {
                    treeTruncNote.setVisibility(View.GONE);
                }
                showTreeSuccess("تم: " + dirCount + " مجلد، " + fileCount + " ملف، حجم النص "
                        + SafUtils.fmtBytes(treeResult.length()) + "، تقدير التوكنز ~" + (treeResult.length() / 4));
                btnTreeRun.setEnabled(true);
                btnTreeCopy.setEnabled(true);
                btnTreeSave.setEnabled(true);
            });
        }).start();
    }

    private void showTreeSuccess(String msg) {
        treeStatus.setText(msg);
        treeStatus.setTextColor(COLOR_SUCCESS);
    }

    private void showTreeError(String msg) {
        treeStatus.setText(msg);
        treeStatus.setTextColor(COLOR_ERROR);
    }

    private String treeSaveFileName() {
        String base = treeFolderName == null || treeFolderName.isEmpty() ? "root" : treeFolderName;
        base = base.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_");
        return base + "-tree.txt";
    }

    private void clearTreeSelection() {
        treeUri = null;
        treeFolderName = "";
        treeResult = "";
        treeStatus.setText("لم يتم اختيار مجلد بعد");
        treeStatus.setTextColor(COLOR_DEFAULT);
        treeOut.setText("");
        treeTruncNote.setVisibility(View.GONE);
        btnTreeRun.setEnabled(false);
        btnTreeCopy.setEnabled(false);
        btnTreeSave.setEnabled(false);
        btnTreeClear.setEnabled(false);
    }

    void walk(String docId, String path, int depth, int max, StringBuilder sb, String indent,
              List<String[]> files, boolean size, boolean skip) {
        if (depth > max) return;
        Uri kids = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId);
        List<String[]> items = new ArrayList<>();
        try (Cursor c = getContentResolver().query(kids, new String[]{
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_SIZE}, null, null, null)) {
            if (c == null) return;
            while (c.moveToNext()) {
                items.add(new String[]{c.getString(0), c.getString(1), c.getString(2),
                        c.isNull(3) ? "0" : String.valueOf(c.getLong(3))});
            }
        } catch (Exception e) {
            sb.append(indent).append("[read error]\n");
            return;
        }
        Collections.sort(items, (a, b) -> {
            boolean da = isDir(a[2]), db = isDir(b[2]);
            if (da != db) return da ? -1 : 1;
            return a[1].compareToIgnoreCase(b[1]);
        });
        for (String[] it : items) {
            String name = it[1];
            if (isDir(it[2])) {
                dirCount++;
                if (skip && SKIP.contains(name)) {
                    sb.append(indent).append(name).append("/ (dir, skipped)\n");
                    continue;
                }
                sb.append(indent).append(name).append("/ (dir)\n");
                walk(it[0], path + name + "/", depth + 1, max, sb, indent + "  ", files, size, skip);
            } else {
                fileCount++;
                String ext = SafUtils.extensionOf(name);
                sb.append(indent).append(name).append(" (file, ").append(ext);
                if (size) sb.append(", ").append(SafUtils.fmtBytes(Long.parseLong(it[3])));
                sb.append(")\n");
                files.add(new String[]{it[0], path + name, ext, it[3]});
            }
        }
    }

    String readText(String docId) {
        try (InputStream is = getContentResolver().openInputStream(
                DocumentsContract.buildDocumentUriUsingTree(treeUri, docId))) {
            if (is == null) return null;
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = is.read(buf)) > 0) bo.write(buf, 0, n);
            return bo.toString("UTF-8");
        } catch (Exception e) {
            return null;
        }
    }

    // ===== Tab 2 Logic (Arabic/English PDF OCR) =====
    private void runOcr() {
        if (ocrInputUri == null) return;
        int pos = spOcrLang.getSelectedItemPosition();
        final String lang = pos == 1 ? PdfOcrProcessor.LANG_ARABIC
                : pos == 2 ? PdfOcrProcessor.LANG_ENGLISH : PdfOcrProcessor.LANG_BOTH;
        final boolean buildPdf = cbSearchablePdf.isChecked();

        btnOcrRun.setEnabled(false);
        btnOcrSavePdf.setEnabled(false);
        btnOcrSaveTxt.setEnabled(false);
        btnOcrCopy.setEnabled(false);
        ocrStatus.setText("جارٍ بدء OCR...");

        new Thread(() -> {
            try {
                PdfOcrProcessor.OcrResult res = PdfOcrProcessor.process(
                        this, ocrInputUri, ocrInputMime, lang, buildPdf,
                        msg -> runOnUiThread(() -> ocrStatus.setText(msg)));
                ocrResult = res;
                final String preview = res.extractedText.length() > PREVIEW_CHARS
                        ? res.extractedText.substring(0, PREVIEW_CHARS) + "\n\n... (preview only)"
                        : res.extractedText;
                runOnUiThread(() -> {
                    ocrOut.setText(preview.isEmpty() ? "[لم يتم العثور على نص]" : preview);
                    ocrStatus.setText("تمت معالجة " + res.pageCount + " صفحة، طول النص "
                            + SafUtils.fmtBytes(res.extractedText.length())
                            + "، تقدير التوكنز ~" + (res.extractedText.length() / 4));
                    btnOcrRun.setEnabled(true);
                    btnOcrSaveTxt.setEnabled(true);
                    btnOcrCopy.setEnabled(true);
                    btnOcrSavePdf.setEnabled(res.searchablePdfFile != null && res.searchablePdfFile.exists());
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    ocrStatus.setText("خطأ OCR: " + e.getMessage());
                    btnOcrRun.setEnabled(true);
                });
            }
        }).start();
    }

    private void importTessFile(Uri uri) {
        new Thread(() -> {
            try {
                String name = SafUtils.getDisplayName(this, uri);
                PdfOcrProcessor.importTrainedData(this, uri, name);
                runOnUiThread(() -> toast("تم استيراد: " + name));
            } catch (Exception e) {
                runOnUiThread(() -> toast("فشل الاستيراد: " + e.getMessage()));
            }
        }).start();
    }

    // ===== Tab 3 Logic (Universal Converter) =====
    private void runConvertSingleFile() {
        if (convFileUri == null) return;
        final FileConverter.Mode mode = FileConverter.Mode.values()[spConvMode.getSelectedItemPosition()];
        final String key = etConvKey.getText().toString();
        btnConvRunFile.setEnabled(false);
        convStatus.setText("جارٍ التحويل...");

        new Thread(() -> {
            try {
                byte[] input = SafUtils.readAllBytes(this, convFileUri);
                String name = SafUtils.getDisplayName(this, convFileUri);
                FileConverter.ConversionOutput out = FileConverter.convertBytes(input, name, mode, key);
                convOutput = out;
                convBatchCombined = "";
                final String preview = out.previewText.length() > PREVIEW_CHARS
                        ? out.previewText.substring(0, PREVIEW_CHARS) + "\n\n... (preview only, save file for full output)"
                        : out.previewText;
                runOnUiThread(() -> {
                    convOut.setText(preview);
                    convStatus.setText(out.summary);
                    btnConvRunFile.setEnabled(true);
                    btnConvCopy.setEnabled(true);
                    btnConvSave.setEnabled(true);
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    convStatus.setText("خطأ: " + e.getMessage());
                    btnConvRunFile.setEnabled(true);
                });
            }
        }).start();
    }

    private void runConvertBatchCombined() {
        if (convDirUri == null) return;
        final FileConverter.Mode mode = FileConverter.Mode.values()[spConvMode.getSelectedItemPosition()];
        final String filterOrKey = etConvKey.getText().toString();
        btnConvRunBatchTxt.setEnabled(false);
        convStatus.setText("جارٍ تحويل المجلد...");

        new Thread(() -> {
            try {
                String combined = FileConverter.batchFolderToCombinedText(this, convDirUri, filterOrKey, mode, filterOrKey);
                convOutput = null;
                convBatchCombined = combined;
                final String preview = combined.length() > PREVIEW_CHARS
                        ? combined.substring(0, PREVIEW_CHARS) + "\n\n... (preview only, save file for full output)"
                        : combined;
                runOnUiThread(() -> {
                    convOut.setText(preview);
                    convStatus.setText("تم الدمج: " + SafUtils.fmtBytes(combined.length())
                            + "، تقدير التوكنز ~" + (combined.length() / 4));
                    btnConvRunBatchTxt.setEnabled(true);
                    btnConvCopy.setEnabled(true);
                    btnConvSave.setEnabled(true);
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    convStatus.setText("خطأ: " + e.getMessage());
                    btnConvRunBatchTxt.setEnabled(true);
                });
            }
        }).start();
    }

    private void runConvertBatchIntoFolder(Uri destDirUri) {
        if (convDirUri == null) return;
        final FileConverter.Mode mode = FileConverter.Mode.values()[spConvMode.getSelectedItemPosition()];
        final String filterOrKey = etConvKey.getText().toString();
        final String extOverride = etConvExt.getText().toString();
        convStatus.setText("جارٍ التحويل والكتابة في المجلد الوجهة...");

        new Thread(() -> {
            try {
                int count = FileConverter.batchConvertIntoFolder(
                        this, convDirUri, destDirUri, filterOrKey, mode, filterOrKey, extOverride);
                runOnUiThread(() -> {
                    convStatus.setText("تم تحويل وحفظ " + count + " ملف داخل المجلد الوجهة");
                    toast("تم تحويل " + count + " ملف");
                });
            } catch (Exception e) {
                runOnUiThread(() -> convStatus.setText("خطأ: " + e.getMessage()));
            }
        }).start();
    }

    // ===== Tab 4 Logic (Folder <-> ZIP/Raw <-> AI Text) =====
    private void runPackFolder() {
        if (packDirUri == null) return;
        final ArchiveTextCodec.PackMode mode = ArchiveTextCodec.PackMode.values()[spPackMode.getSelectedItemPosition()];
        final boolean skip = cbPackSkip.isChecked();
        final boolean includeBin = cbPackBinB64.isChecked();

        btnPackRun.setEnabled(false);
        packStatus.setText("جارٍ ضغط وتحويل المجلد...");

        new Thread(() -> {
            try {
                ArchiveTextCodec.PackResult res = ArchiveTextCodec.packFolder(this, packDirUri, mode, skip, includeBin);
                packResult = res;
                runOnUiThread(() -> {
                    packOut.setText(res.previewText);
                    StringBuilder st = new StringBuilder();
                    st.append("تم: ").append(res.fileCount).append(" ملف، الأصل ")
                            .append(SafUtils.fmtBytes(res.rawBytesTotal));
                    if (res.archiveBytes > 0) {
                        st.append("، الأرشيف ").append(SafUtils.fmtBytes(res.archiveBytes));
                    }
                    st.append("، النص ").append(SafUtils.fmtBytes(res.textChars))
                            .append("، تقدير التوكنز ~").append(res.textChars / 4);
                    packStatus.setText(st.toString());
                    btnPackRun.setEnabled(true);
                    btnPackSaveTxt.setEnabled(true);
                    btnPackCopy.setEnabled(true);
                    btnPackSaveArchive.setEnabled(res.archiveFile != null && res.archiveFile.exists());
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    packStatus.setText("خطأ: " + e.getMessage());
                    btnPackRun.setEnabled(true);
                });
            }
        }).start();
    }

    private void runUnpackToFolder(Uri destDirUri) {
        if (unpackTxtUri == null) return;
        packStatus.setText("جارٍ استخراج الملفات من النص...");
        new Thread(() -> {
            try {
                int count = ArchiveTextCodec.unpackTextArchiveToFolder(this, unpackTxtUri, destDirUri);
                runOnUiThread(() -> {
                    packStatus.setText("تمت استعادة وفك " + count + " ملف في المجلد الوجهة");
                    toast("تمت استعادة " + count + " ملف");
                });
            } catch (Exception e) {
                runOnUiThread(() -> packStatus.setText("خطأ في الاستعادة: " + e.getMessage()));
            }
        }).start();
    }

    private void runUnpackToZip(Uri outZipUri) {
        if (unpackTxtUri == null) return;
        packStatus.setText("جارٍ تحويل النص إلى ملف .zip...");
        new Thread(() -> {
            try {
                byte[] bytes = ArchiveTextCodec.extractArchiveBytesFromText(this, unpackTxtUri);
                SafUtils.writeAllBytes(this, outZipUri, bytes);
                runOnUiThread(() -> {
                    packStatus.setText("تم حفظ الأرشيف: " + SafUtils.fmtBytes(bytes.length));
                    toast("تم الحفظ");
                });
            } catch (Exception e) {
                runOnUiThread(() -> packStatus.setText("خطأ: " + e.getMessage()));
            }
        }).start();
    }

    // ===== UI Helpers =====
    private LinearLayout makeTabContainer() {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(16), dp(15), dp(16), dp(18));
        return col;
    }

    private ScrollView wrapScroll(View child) {
        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        sv.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        // warm paper card: beveled gradient surface, soft elevation shadow
        sv.setBackground(new UiTheme.BevelDrawable(dp(22),
                0xFFFEFCF7, 0xFFF4ECDE, 0xFFD7C8AE, dp(1.2f), 28));
        sv.setElevation(dp(4));
        UiTheme.roundOutline(sv, 22f);
        sv.setClipToOutline(true);
        sv.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        sv.setVerticalScrollBarEnabled(false);

        // consistent breathing room between stacked blocks
        if (child instanceof LinearLayout) {
            LinearLayout col = (LinearLayout) child;
            for (int i = 1; i < col.getChildCount(); i++) {
                View v = col.getChildAt(i);
                ViewGroup.LayoutParams lp = v.getLayoutParams();
                if (lp instanceof LinearLayout.LayoutParams) {
                    LinearLayout.LayoutParams llp = (LinearLayout.LayoutParams) lp;
                    if (llp.topMargin < dp(10)) llp.topMargin = dp(10);
                    v.setLayoutParams(llp);
                }
            }
        }
        sv.addView(child);
        return sv;
    }

    private LinearLayout makeHorizontalRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        return row;
    }

    private Button baseButton(String label, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(label);
        b.setOnClickListener(l);
        b.setContentDescription(label);
        return b;
    }

    private Button makePrimaryButton(String label, int iconKind, View.OnClickListener l) {
        Button b = baseButton(label, l);
        UiTheme.stylePrimary(b, this, iconKind);
        return b;
    }

    private Button makePickButton(String label, int iconKind, View.OnClickListener l) {
        Button b = baseButton(label, l);
        UiTheme.stylePick(b, this, iconKind);
        return b;
    }

    private Button makeGhostButton(String label, int iconKind, View.OnClickListener l) {
        Button b = baseButton(label, l);
        UiTheme.styleGhost(b, this, iconKind);
        return b;
    }

    private Button makeRowButton(String label, LinearLayout row, View.OnClickListener l) {
        return makeRowButton(label, -1, row, l);
    }

    private Button makeRowButton(String label, int iconKind, LinearLayout row, View.OnClickListener l) {
        Button b = baseButton(label, l);
        UiTheme.styleRow(b, this, iconKind);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(dp(3), 0, dp(3), 0);
        row.addView(b, lp);
        return b;
    }

    private TextView makeStatus(String initial, LinearLayout parent) {
        TextView tv = new TextView(this);
        tv.setText(initial);
        tv.setTextColor(COLOR_DEFAULT);
        UiTheme.styleStatus(tv, this);
        parent.addView(tv);
        return tv;
    }

    private Spinner makeSpinner(String[] items, LinearLayout parent) {
        Spinner s = new Spinner(this);
        UiTheme.styleSpinner(s, this);
        s.setAdapter(UiTheme.spinnerAdapter(this, items));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(8), 0, 0);
        parent.addView(s, lp);
        return s;
    }

    private TextView makePreviewBox(LinearLayout parent) {
        TextView tv = new TextView(this);
        UiTheme.stylePreview(tv, this);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(12), 0, dp(12));
        parent.addView(tv, lp);
        return tv;
    }

    CheckBox check(String t, boolean on, LinearLayout p) {
        CheckBox c = new CheckBox(this);
        c.setText(t);
        c.setChecked(on);
        c.setContentDescription(t);
        UiTheme.styleCheck(c, this);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(2), dp(4), dp(2), 0);
        p.addView(c, lp);
        return c;
    }

    EditText field(String hint, String val, boolean numeric, LinearLayout p) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setText(val);
        e.setInputType(numeric ? InputType.TYPE_CLASS_NUMBER : InputType.TYPE_CLASS_TEXT);
        UiTheme.styleInput(e, this);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(8), 0, 0);
        p.addView(e, lp);
        return e;
    }

    private void createFileIntent(String mime, String suggestedName, int reqCode) {
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType(mime);
        i.putExtra(Intent.EXTRA_TITLE, suggestedName);
        startActivityForResult(i, reqCode);
    }

    private void copyText(String txt) {
        if (txt == null || txt.isEmpty()) return;
        if (txt.length() > MAX_CLIPBOARD_CHARS) {
            toast("النص كبير جدا للنسخ، استخدم حفظ كملف");
            return;
        }
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        cm.setPrimaryClip(ClipData.newPlainText("treemapper", txt));
        toast("تم النسخ");
    }

    private void saveStringToUri(String content, Uri uri) {
        try {
            SafUtils.writeUtf8(this, uri, content != null ? content : "");
            toast("تم الحفظ");
        } catch (Exception e) {
            toast("فشل الحفظ: " + e.getMessage());
        }
    }

    private void saveBytesToUriAsync(byte[] data, Uri uri, String okMsg) {
        new Thread(() -> {
            try {
                SafUtils.writeAllBytes(this, uri, data);
                runOnUiThread(() -> toast(okMsg));
            } catch (Exception e) {
                runOnUiThread(() -> toast("فشل الحفظ: " + e.getMessage()));
            }
        }).start();
    }

    private void saveFileToUriAsync(File src, Uri uri, String okMsg) {
        new Thread(() -> {
            try (InputStream is = new FileInputStream(src);
                 OutputStream os = getContentResolver().openOutputStream(uri)) {
                if (os == null) throw new IOException("Cannot open output stream");
                byte[] buf = new byte[16384];
                int n;
                while ((n = is.read(buf)) > 0) os.write(buf, 0, n);
                os.flush();
                runOnUiThread(() -> toast(okMsg));
            } catch (Exception e) {
                runOnUiThread(() -> toast("فشل الحفظ: " + e.getMessage()));
            }
        }).start();
    }

    static boolean isDir(String mime) {
        return DocumentsContract.Document.MIME_TYPE_DIR.equals(mime);
    }

    static int num(EditText e, int def) {
        try {
            return Integer.parseInt(e.getText().toString().trim());
        } catch (Exception x) {
            return def;
        }
    }
    void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }
}
