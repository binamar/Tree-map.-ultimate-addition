import { useRef, useState } from 'react';
import {
  AlertCircle,
  Check,
  Copy,
  Download,
  FolderOpen,
  Info,
  Loader2,
  Play,
  X,
} from 'lucide-react';
import {
  buildTreeFromFiles,
  MAX_CLIPBOARD_CHARS,
  type TreeResult,
} from './treeMapper';

type NoticeType = 'success' | 'error' | 'info';

export default function App() {
  const inputRef = useRef<HTMLInputElement>(null);
  const noticeTimer = useRef<ReturnType<typeof setTimeout> | null>(null);

  const [selectedFiles, setSelectedFiles] = useState<File[]>([]);
  const [folderName, setFolderName] = useState<string>('');
  const [showSize, setShowSize] = useState(true);
  const [skipHeavy, setSkipHeavy] = useState(true);
  const [includeContent, setIncludeContent] = useState(false);
  const [maxDepthInput, setMaxDepthInput] = useState<string>('10');
  const [maxKbInput, setMaxKbInput] = useState<string>('200');

  const [isRunning, setIsRunning] = useState(false);
  const [result, setResult] = useState<TreeResult | null>(null);
  const [notice, setNoticeState] = useState<string>('');
  const [noticeType, setNoticeType] = useState<NoticeType>('info');
  const [copied, setCopied] = useState(false);

  const clearNoticeTimer = () => {
    if (noticeTimer.current) {
      clearTimeout(noticeTimer.current);
      noticeTimer.current = null;
    }
  };

  const setNotice = (msg: string, type: NoticeType = 'info', ms = 4000) => {
    clearNoticeTimer();
    setNoticeState(msg);
    setNoticeType(type);
    if (msg && type !== 'error') {
      noticeTimer.current = window.setTimeout(() => {
        setNoticeState('');
        noticeTimer.current = null;
      }, ms);
    }
  };

  const handleFolderChange = (e: React.ChangeEvent<HTMLInputElement>) => {
    const files = Array.from(e.target.files ?? []);
    if (files.length === 0) return;

    const firstRel = files[0].webkitRelativePath || files[0].name;
    const root = firstRel.includes('/') ? firstRel.split('/')[0] : firstRel;
    setSelectedFiles(files);
    setFolderName(root || 'root');
    setResult(null);
    setNotice('');
  };

  const isPositiveInt = (val: string) => {
    const parsed = Number.parseInt(val.trim(), 10);
    return Number.isFinite(parsed) && parsed > 0;
  };

  const parsePositiveInt = (val: string, fallback: number): number => {
    return isPositiveInt(val) ? Number.parseInt(val.trim(), 10) : fallback;
  };

  const maxDepthValid = maxDepthInput.trim() === '' || isPositiveInt(maxDepthInput);
  const maxKbValid = maxKbInput.trim() === '' || isPositiveInt(maxKbInput);

  const handleGenerate = async () => {
    if (selectedFiles.length === 0 || isRunning) return;
    setIsRunning(true);
    setNotice('');

    try {
      const output = await buildTreeFromFiles(selectedFiles, {
        showSize,
        skipHeavy,
        includeContent,
        maxDepth: parsePositiveInt(maxDepthInput, 10),
        maxKb: parsePositiveInt(maxKbInput, 200),
      });
      setResult(output);
      setNotice(
        `تم: ${output.dirCount} مجلد، ${output.fileCount} ملف، حجم النص ${output.charCount.toLocaleString(
          'en-US'
        )} حرف، تقدير التوكنز ~${output.estimatedTokens.toLocaleString('en-US')}`,
        'success'
      );
    } catch (err) {
      setNotice(err instanceof Error ? err.message : 'تعذر إنشاء الشجرة', 'error');
    } finally {
      setIsRunning(false);
    }
  };

  const handleCopy = async () => {
    if (!result) return;
    if (result.fullText.length > MAX_CLIPBOARD_CHARS) {
      setNotice('النص كبير جدا للنسخ، استخدم حفظ كملف', 'error');
      return;
    }
    try {
      await navigator.clipboard.writeText(result.fullText);
      setCopied(true);
      setNotice('تم النسخ إلى الحافظة', 'success');
      window.setTimeout(() => setCopied(false), 1800);
    } catch {
      setNotice('تعذر النسخ إلى الحافظة', 'error');
    }
  };

  const handleSave = () => {
    if (!result) return;
    const safeName = folderName
      .replace(/[^a-z0-9]+/gi, '_')
      .replace(/^_+|_+$/g, '') || 'root';
    const blob = new Blob([result.fullText], { type: 'text/plain;charset=utf-8' });
    const url = URL.createObjectURL(blob);
    const link = document.createElement('a');
    link.href = url;
    link.download = `${safeName}-tree.txt`;
    document.body.appendChild(link);
    link.click();
    link.remove();
    URL.revokeObjectURL(url);
    setNotice('تم الحفظ كملف', 'success');
  };

  const handleClearSelection = () => {
    setSelectedFiles([]);
    setFolderName('');
    setResult(null);
    setNotice('');
  };

  const statusText = isRunning
    ? 'جارٍ العمل...'
    : result
      ? `تم: ${result.dirCount} مجلد، ${result.fileCount} ملف، حجم النص ${result.charCount.toLocaleString('en-US')} حرف، تقدير التوكنز ~${result.estimatedTokens.toLocaleString('en-US')}`
      : folderName
        ? `المجلد: ${folderName} (${selectedFiles.length.toLocaleString('en-US')} ملف)`
        : 'لم يتم اختيار مجلد بعد';

  return (
    <div className="min-h-screen bg-slate-50 text-slate-900 flex flex-col">
      {/* Skip link for keyboard users */}
      <a
        href="#main"
        className="sr-only focus:not-sr-only fixed top-4 left-4 z-50 px-3 py-2 text-sm font-medium text-white bg-slate-900 rounded-lg shadow-lg"
      >
        انتقل إلى المحتوى الرئيسي
      </a>

      <header id="top" className="border-b border-slate-200 bg-white">
        <div className="max-w-6xl mx-auto px-6 py-4 flex items-center justify-between gap-8">
          <a
            href="#top"
            className="text-lg font-bold tracking-tight text-slate-900 whitespace-nowrap shrink-0"
          >
            TreeMapper
          </a>

          <nav className="hidden md:flex items-center gap-6 text-sm font-medium text-slate-600">
            <a
              href="#controls"
              className="hover:text-slate-900 transition-colors whitespace-nowrap shrink-0"
            >
              الإعدادات
            </a>
            <a
              href="#output"
              className="hover:text-slate-900 transition-colors whitespace-nowrap shrink-0"
            >
              المعاينة
            </a>
          </nav>

          <button
            type="button"
            onClick={() => inputRef.current?.click()}
            aria-controls="folder-picker"
            className="inline-flex items-center gap-2 px-4 py-2 text-xs font-semibold text-white bg-emerald-700 hover:bg-emerald-800 rounded-lg transition-colors whitespace-nowrap shrink-0 cursor-pointer"
          >
            <FolderOpen className="w-4 h-4 shrink-0" />
            <span>اختيار مجلد</span>
          </button>

          <input
            ref={inputRef}
            id="folder-picker"
            type="file"
            aria-label="اختيار مجلد"
            className="hidden"
            onChange={handleFolderChange}
            {...({
              webkitdirectory: true,
              directory: true,
            } as React.InputHTMLAttributes<HTMLInputElement>)}
          />
        </div>
      </header>

      <main id="main" className="flex-1 max-w-6xl w-full mx-auto px-6 py-8 grid grid-cols-1 lg:grid-cols-12 gap-6 items-start">
        {/* Polite live region so screen readers announce transient notices */}
        <div aria-live="polite" aria-atomic="true" className="sr-only">
          {notice}
        </div>

        <section
          id="controls"
          className="lg:col-span-4 bg-white border border-slate-200 rounded-xl p-6 space-y-5"
        >
          <div className="space-y-1">
            <h1 className="text-xl font-semibold text-slate-900">خريطة المجلدات</h1>
            <p className="text-sm text-slate-600 leading-relaxed">
              تصدير بنية المجلدات والملفات كنص منسق مع تقدير عدد التوكنز.
            </p>
          </div>

          <div className="pt-2 border-t border-slate-100 space-y-3">
            <div className="flex items-start gap-3">
              <input
                id="show-size"
                type="checkbox"
                checked={showSize}
                onChange={(e) => setShowSize(e.target.checked)}
                className="mt-1 h-4 w-4 accent-emerald-700 rounded shrink-0"
              />
              <label htmlFor="show-size" className="text-sm text-slate-800 cursor-pointer leading-6">
                إظهار حجم الملفات
              </label>
            </div>

            <div className="flex items-start gap-3">
              <input
                id="skip-heavy"
                type="checkbox"
                checked={skipHeavy}
                onChange={(e) => setSkipHeavy(e.target.checked)}
                className="mt-1 h-4 w-4 accent-emerald-700 rounded shrink-0"
              />
              <label
                htmlFor="skip-heavy"
                className="text-sm text-slate-800 cursor-pointer leading-6"
              >
                تخطي المجلدات الثقيلة (.git, node_modules, build)
              </label>
            </div>

            <div className="flex items-start gap-3">
              <input
                id="include-content"
                type="checkbox"
                checked={includeContent}
                onChange={(e) => setIncludeContent(e.target.checked)}
                className="mt-1 h-4 w-4 accent-emerald-700 rounded shrink-0"
              />
              <label
                htmlFor="include-content"
                className="text-sm text-slate-800 cursor-pointer leading-6"
              >
                تضمين محتوى الملفات النصية
              </label>
            </div>
          </div>

          <div className="pt-2 border-t border-slate-100 grid grid-cols-2 gap-4">
            <label className="block space-y-1.5">
              <span className="block text-xs font-medium text-slate-600">
                أقصى عمق للشجرة
              </span>
              <input
                id="max-depth"
                type="number"
                min={1}
                value={maxDepthInput}
                onChange={(e) => setMaxDepthInput(e.target.value)}
                aria-invalid={
                  maxDepthInput.trim() !== '' && !maxDepthValid ? 'true' : 'false'
                }
                aria-describedby="max-depth-hint"
                className={`w-full px-3 py-2 text-sm font-mono tabular-nums bg-slate-50 border rounded-lg focus:outline-none focus:ring-2 focus:ring-emerald-600/30 ${
                  maxDepthInput.trim() !== '' && !maxDepthValid
                    ? 'border-red-500 ring-1 ring-red-500/20'
                    : 'border-slate-200 focus:border-emerald-700'
                }`}
              />
              <p id="max-depth-hint" className="text-xs text-slate-500">
                مثال: 10
              </p>
            </label>

            <label className="block space-y-1.5">
              <span className="block text-xs font-medium text-slate-600">
                أقصى حجم للملف (KB)
              </span>
              <input
                id="max-kb"
                type="number"
                min={1}
                value={maxKbInput}
                onChange={(e) => setMaxKbInput(e.target.value)}
                aria-invalid={maxKbInput.trim() !== '' && !maxKbValid ? 'true' : 'false'}
                aria-describedby="max-kb-hint"
                className={`w-full px-3 py-2 text-sm font-mono tabular-nums bg-slate-50 border rounded-lg focus:outline-none focus:ring-2 focus:ring-emerald-600/30 ${
                  maxKbInput.trim() !== '' && !maxKbValid
                    ? 'border-red-500 ring-1 ring-red-500/20'
                    : 'border-slate-200 focus:border-emerald-700'
                }`}
              />
              <p id="max-kb-hint" className="text-xs text-slate-500">مثال: 200</p>
            </label>
          </div>

          <div className="pt-2 space-y-3">
            <button
              type="button"
              disabled={selectedFiles.length === 0 || isRunning}
              aria-busy={isRunning}
              onClick={handleGenerate}
              className="w-full inline-flex items-center justify-center gap-2 px-4 py-2.5 text-sm font-semibold text-white bg-slate-900 hover:bg-slate-800 disabled:bg-slate-300 disabled:text-slate-500 disabled:cursor-not-allowed rounded-lg transition-colors whitespace-nowrap shrink-0 cursor-pointer"
            >
              {isRunning ? (
                <Loader2 className="w-4 h-4 animate-spin shrink-0" />
              ) : (
                <Play className="w-4 h-4 shrink-0" />
              )}
              <span>{isRunning ? 'جارٍ العمل...' : 'إنشاء الشجرة'}</span>
            </button>

            <div className="grid grid-cols-2 gap-3">
              <button
                type="button"
                disabled={!result}
                onClick={handleCopy}
                aria-pressed={copied}
                className="inline-flex items-center justify-center gap-2 px-3 py-2 text-xs font-semibold text-slate-800 bg-slate-100 hover:bg-slate-200 disabled:opacity-40 disabled:cursor-not-allowed rounded-lg transition-colors whitespace-nowrap shrink-0 cursor-pointer"
              >
                {copied ? (
                  <Check className="w-3.5 h-3.5 text-emerald-700 shrink-0" />
                ) : (
                  <Copy className="w-3.5 h-3.5 shrink-0" />
                )}
                <span>نسخ</span>
              </button>

              <button
                type="button"
                disabled={!result}
                onClick={handleSave}
                className="inline-flex items-center justify-center gap-2 px-3 py-2 text-xs font-semibold text-slate-800 bg-slate-100 hover:bg-slate-200 disabled:opacity-40 disabled:cursor-not-allowed rounded-lg transition-colors whitespace-nowrap shrink-0 cursor-pointer"
              >
                <Download className="w-3.5 h-3.5 shrink-0" />
                <span>حفظ كملف txt</span>
              </button>
            </div>

            {selectedFiles.length > 0 && (
              <button
                type="button"
                onClick={handleClearSelection}
                className="w-full inline-flex items-center justify-center gap-2 px-3 py-2 text-xs font-medium text-slate-500 bg-white border border-slate-200 hover:bg-slate-50 hover:text-slate-900 rounded-lg transition-colors whitespace-nowrap shrink-0 cursor-pointer"
              >
                <X className="w-3.5 h-3.5 shrink-0" />
                <span>إلغاء الاختيار</span>
              </button>
            )}
          </div>

          <div className="pt-3 border-t border-slate-100 space-y-1">
            <p className="text-xs text-slate-600 tabular-nums leading-relaxed">
              {statusText}
            </p>
            {notice && (
              <div
                className="flex items-start gap-2 px-3 py-2 rounded-lg border text-sm"
                role="status"
                aria-live="polite"
                aria-atomic="true"
              >
                {noticeType === 'error' ? (
                  <AlertCircle className="w-4 h-4 mt-0.5 shrink-0 text-rose-600" />
                ) : (
                  <Info className="w-4 h-4 mt-0.5 shrink-0 text-slate-500" />
                )}
                <span className={noticeType === 'error' ? 'text-rose-700' : 'text-emerald-700'}>
                  {notice}
                </span>
                <button
                  type="button"
                  onClick={() => {
                    clearNoticeTimer();
                    setNoticeState('');
                  }}
                  aria-label="إخفاء الإخطار"
                  className="ml-auto shrink-0 p-1 text-slate-400 hover:text-slate-600 rounded hover:bg-slate-100"
                >
                  <X className="w-3.5 h-3.5" />
                </button>
              </div>
            )}
          </div>
        </section>

        <section
          id="output"
          className="lg:col-span-8 bg-white border border-slate-200 rounded-xl overflow-hidden flex flex-col min-h-[540px]"
        >
          <div className="px-5 py-3.5 border-b border-slate-200 flex items-center justify-between gap-4">
            <h2 className="text-sm font-semibold text-slate-900">المعاينة النصية</h2>
            {result && (
              <div className="flex flex-col sm:flex-row gap-2 sm:items-center sm:gap-3 text-xs text-slate-500 tabular-nums">
                <span>{result.dirCount} مجلد</span>
                <span aria-hidden="true">·</span>
                <span>{result.fileCount} ملف</span>
                <span aria-hidden="true">·</span>
                <span>~{result.estimatedTokens.toLocaleString('en-US')} tokens</span>
                {result.truncatedPreview && (
                  <span className="text-amber-700 font-medium bg-amber-50 border border-amber-100 px-2 py-0.5 rounded">
                    معاينة جزئية
                  </span>
                )}
              </div>
            )}
          </div>

          {result ? (
            <pre
              id="tree-preview"
              dir="ltr"
              tabIndex={0}
              aria-label="معاينة شجرة الملفات"
              className="flex-1 p-5 text-xs leading-relaxed font-mono text-slate-800 bg-slate-50/50 overflow-auto max-h-[680px] focus:outline-none focus:ring-2 focus:ring-emerald-600/30 rounded-md"
            >
              {result.previewText}
            </pre>
          ) : (
            <div className="flex-1 flex flex-col items-center justify-center p-10 text-center space-y-4">
              <div className="space-y-1.5 max-w-md">
                <p className="text-sm font-medium text-slate-900">
                  اختر مجلداً لإنشاء شجرة الملفات
                </p>
                <p className="text-xs text-slate-500 leading-relaxed">
                  اضغط على «اختيار مجلد» في الأعلى، ثم «إنشاء الشجرة» لعرض
                  الهيكل ونسخه أو حفظه بصيغة txt.
                </p>
              </div>
              <button
                type="button"
                onClick={() => inputRef.current?.click()}
                className="inline-flex items-center gap-2 px-4 py-2 text-xs font-semibold text-emerald-800 bg-emerald-50 hover:bg-emerald-100 border border-emerald-200 rounded-lg transition-colors whitespace-nowrap shrink-0 cursor-pointer"
              >
                <FolderOpen className="w-4 h-4 shrink-0" />
                <span>اختيار مجلد</span>
              </button>
            </div>
          )}
        </section>
      </main>
    </div>
  );
}
