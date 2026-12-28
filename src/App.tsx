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

function TreeEmblem({ className = 'w-9 h-9' }: { className?: string }) {
  return (
    <svg
      viewBox="0 0 64 64"
      className={className}
      aria-hidden="true"
      focusable="false"
    >
      <ellipse cx="32" cy="56.5" rx="16" ry="4" fill="rgba(0,0,0,0.32)" />
      <path
        d="M28.4 56 Q29.6 48 29.3 43.4 L25.6 37.2 L28.9 39.4 L31.6 44.2 L34.2 37.8 L36.6 39.6 L33.8 44.8 Q34.3 50 35.6 56 Z"
        fill="#7a5330"
      />
      <path d="M31.8 45 L31.4 55.4 M33.4 46 L33.8 55" stroke="#3d2410" strokeWidth="0.8" opacity="0.55" />
      <g fill="#12301f">
        <circle cx="23.5" cy="30" r="11.5" />
        <circle cx="40.5" cy="30" r="11.5" />
        <circle cx="32" cy="21.5" r="12.5" />
        <circle cx="32" cy="34.5" r="11.5" />
        <circle cx="19.5" cy="37.5" r="8" />
        <circle cx="44.5" cy="37.5" r="8" />
      </g>
      <g fill="#2f744f">
        <circle cx="25" cy="27" r="9.2" />
        <circle cx="38.5" cy="27" r="9.2" />
        <circle cx="31.5" cy="20" r="10" />
        <circle cx="32" cy="31" r="8.2" />
      </g>
      <circle cx="27.5" cy="22.5" r="6.2" fill="#4f9a6c" />
      <circle cx="34.5" cy="18.2" r="5.6" fill="#63ae7f" />
      <circle cx="22.4" cy="27.4" r="4.6" fill="#468e63" />
      <g fill="rgba(255,255,255,0.22)">
        <circle cx="26.4" cy="19.6" r="2.3" />
        <circle cx="33.4" cy="16.2" r="1.8" />
        <circle cx="21.6" cy="25.4" r="1.5" />
      </g>
      <g>
        <circle cx="22.6" cy="33.2" r="1.9" fill="#d99a43" />
        <circle cx="41.2" cy="24.6" r="1.8" fill="#e7a94b" />
        <circle cx="33.2" cy="31.8" r="1.7" fill="#c98a36" />
      </g>
    </svg>
  );
}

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
    <div className="tm-shell min-h-screen text-stone-900 flex flex-col">
      {/* Skip link for keyboard users */}
      <a
        href="#main"
        className="sr-only focus:not-sr-only fixed top-4 left-4 z-50 px-3 py-2 text-sm font-medium text-white bg-emerald-900 rounded-lg shadow-lg focus:outline focus:outline-2 focus:outline-amber-400"
      >
        انتقل إلى المحتوى الرئيسي
      </a>

      <header id="top" className="tm-wood">
        <div className="max-w-6xl mx-auto px-6 pt-5 pb-6 flex items-center justify-between gap-8">
          <a
            href="#top"
            className="flex items-center gap-3 text-lg font-bold tracking-tight text-[#fbf1de] whitespace-nowrap shrink-0 rounded-xl focus:outline-none focus-visible:ring-2 focus-visible:ring-amber-300/70"
          >
            <TreeEmblem className="w-10 h-10 drop-shadow-[0_2px_3px_rgba(0,0,0,0.45)]" />
            <span className="flex flex-col leading-tight">
              <span className="text-xl tracking-tight [text-shadow:0_1px_2px_rgba(0,0,0,0.45)]">
                TreeMapper
              </span>
              <span className="text-[11px] font-medium text-[#e8d5b2] tracking-wide">
                Ultimate · خريطة المجلدات ونصوصها
              </span>
            </span>
          </a>

          <nav className="hidden md:flex items-center gap-6 text-sm font-medium text-[#ecdcc0]">
            <a
              href="#controls"
              className="hover:text-white transition-colors whitespace-nowrap shrink-0 rounded focus:outline-none focus-visible:ring-2 focus-visible:ring-amber-300/70"
            >
              الإعدادات
            </a>
            <a
              href="#output"
              className="hover:text-white transition-colors whitespace-nowrap shrink-0 rounded focus:outline-none focus-visible:ring-2 focus-visible:ring-amber-300/70"
            >
              المعاينة
            </a>
          </nav>

          <button
            type="button"
            onClick={() => inputRef.current?.click()}
            aria-controls="folder-picker"
            className="tm-btn-gold inline-flex items-center gap-2 px-4 py-2 text-xs font-semibold rounded-xl whitespace-nowrap shrink-0 cursor-pointer"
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

      <main id="main" className="flex-1 max-w-6xl w-full mx-auto px-6 py-9 grid grid-cols-1 lg:grid-cols-12 gap-6 items-start">
        {/* Polite live region so screen readers announce transient notices */}
        <div aria-live="polite" aria-atomic="true" className="sr-only">
          {notice}
        </div>

        <section
          id="controls"
          className="tm-card lg:col-span-4 p-6 space-y-5"
        >
          <div className="space-y-1.5">
            <span className="inline-flex items-center gap-1.5 text-[11px] font-semibold tracking-wide text-emerald-800/80">
              <span className="inline-block w-1.5 h-1.5 rounded-full bg-amber-500" aria-hidden="true" />
              دفتر الميدان
            </span>
            <h1 className="text-xl font-bold text-stone-900">خريطة المجلدات</h1>
            <p className="text-sm text-stone-600 leading-relaxed">
              تصدير بنية المجلدات والملفات كنص منسق مع تقدير عدد التوكنز.
            </p>
          </div>

          <div className="pt-4 border-t tm-rule space-y-3">
            <div className="flex items-start gap-3">
              <input
                id="show-size"
                type="checkbox"
                checked={showSize}
                onChange={(e) => setShowSize(e.target.checked)}
                className="mt-1 h-4 w-4 accent-emerald-700 rounded shrink-0 cursor-pointer"
              />
              <label htmlFor="show-size" className="text-sm text-stone-800 cursor-pointer leading-6">
                إظهار حجم الملفات
              </label>
            </div>

            <div className="flex items-start gap-3">
              <input
                id="skip-heavy"
                type="checkbox"
                checked={skipHeavy}
                onChange={(e) => setSkipHeavy(e.target.checked)}
                className="mt-1 h-4 w-4 accent-emerald-700 rounded shrink-0 cursor-pointer"
              />
              <label
                htmlFor="skip-heavy"
                className="text-sm text-stone-800 cursor-pointer leading-6"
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
                className="mt-1 h-4 w-4 accent-emerald-700 rounded shrink-0 cursor-pointer"
              />
              <label
                htmlFor="include-content"
                className="text-sm text-stone-800 cursor-pointer leading-6"
              >
                تضمين محتوى الملفات النصية
              </label>
            </div>
          </div>

          <div className="pt-4 border-t tm-rule grid grid-cols-2 gap-4">
            <label className="block space-y-1.5">
              <span className="block text-xs font-semibold text-stone-700">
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
                className={`tm-input w-full px-3 py-2 text-sm font-mono tabular-nums ${
                  maxDepthInput.trim() !== '' && !maxDepthValid ? 'tm-input-error' : ''
                }`}
              />
              <p id="max-depth-hint" className="text-[11px] text-stone-500">
                مثال: 10
              </p>
            </label>

            <label className="block space-y-1.5">
              <span className="block text-xs font-semibold text-stone-700">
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
                className={`tm-input w-full px-3 py-2 text-sm font-mono tabular-nums ${
                  maxKbInput.trim() !== '' && !maxKbValid ? 'tm-input-error' : ''
                }`}
              />
              <p id="max-kb-hint" className="text-[11px] text-stone-500">مثال: 200</p>
            </label>
          </div>

          <div className="pt-2 space-y-3">
            <button
              type="button"
              disabled={selectedFiles.length === 0 || isRunning}
              aria-busy={isRunning}
              onClick={handleGenerate}
              className="tm-btn-primary w-full inline-flex items-center justify-center gap-2 px-4 py-3 text-sm font-semibold disabled:cursor-not-allowed rounded-xl whitespace-nowrap shrink-0 cursor-pointer"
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
                className="tm-btn-paper inline-flex items-center justify-center gap-2 px-3 py-2 text-xs font-semibold disabled:cursor-not-allowed rounded-xl whitespace-nowrap shrink-0 cursor-pointer"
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
                className="tm-btn-paper inline-flex items-center justify-center gap-2 px-3 py-2 text-xs font-semibold disabled:cursor-not-allowed rounded-xl whitespace-nowrap shrink-0 cursor-pointer"
              >
                <Download className="w-3.5 h-3.5 shrink-0" />
                <span>حفظ كملف txt</span>
              </button>
            </div>

            {selectedFiles.length > 0 && (
              <button
                type="button"
                onClick={handleClearSelection}
                className="tm-btn-ghost w-full inline-flex items-center justify-center gap-2 px-3 py-2 text-xs font-medium rounded-xl whitespace-nowrap shrink-0 cursor-pointer"
              >
                <X className="w-3.5 h-3.5 shrink-0" />
                <span>إلغاء الاختيار</span>
              </button>
            )}
          </div>

          <div className="pt-4 border-t tm-rule space-y-2">
            <div className="tm-inset px-3 py-2">
              <p className="text-xs text-stone-700 tabular-nums leading-relaxed">{statusText}</p>
            </div>
            {notice && (
              <div
                className={`tm-notice flex items-start gap-2 px-3 py-2 text-sm ${
                  noticeType === 'error'
                    ? 'tm-notice-error'
                    : noticeType === 'success'
                      ? 'tm-notice-ok'
                      : 'tm-notice-info'
                }`}
                role="status"
                aria-live="polite"
                aria-atomic="true"
              >
                {noticeType === 'error' ? (
                  <AlertCircle className="w-4 h-4 mt-0.5 shrink-0 text-[#a8261e]" />
                ) : noticeType === 'success' ? (
                  <Check className="w-4 h-4 mt-0.5 shrink-0 text-[#1f6b45]" />
                ) : (
                  <Info className="w-4 h-4 mt-0.5 shrink-0 text-[#6b573a]" />
                )}
                <span className="leading-relaxed">{notice}</span>
                <button
                  type="button"
                  onClick={() => {
                    clearNoticeTimer();
                    setNoticeState('');
                  }}
                  aria-label="إخفاء الإخطار"
                  className="ml-auto shrink-0 p-1 text-stone-500 hover:text-stone-800 rounded-lg hover:bg-black/5"
                >
                  <X className="w-3.5 h-3.5" />
                </button>
              </div>
            )}
          </div>
        </section>

        <section
          id="output"
          className="tm-card lg:col-span-8 overflow-hidden flex flex-col min-h-[540px]"
        >
          <div className="px-5 py-3.5 border-b tm-rule bg-gradient-to-b from-[#fdfaf3] to-[#f4ecde] flex items-center justify-between gap-4">
            <h2 className="flex items-center gap-2 text-sm font-bold text-stone-900">
              <span className="inline-block w-2 h-2 rounded-full bg-emerald-700 shadow-[0_0_0_3px_rgba(35,91,61,0.15)]" aria-hidden="true" />
              المعاينة النصية
            </h2>
            {result && (
              <div className="flex flex-col sm:flex-row gap-2 sm:items-center sm:gap-3 text-xs text-stone-600 tabular-nums">
                <span className="inline-flex items-center gap-1.5">
                  <span className="font-semibold text-stone-800">{result.dirCount}</span> مجلد
                </span>
                <span aria-hidden="true" className="text-stone-400">·</span>
                <span className="inline-flex items-center gap-1.5">
                  <span className="font-semibold text-stone-800">{result.fileCount}</span> ملف
                </span>
                <span aria-hidden="true" className="text-stone-400">·</span>
                <span>
                  ~<span className="font-semibold text-stone-800">{result.estimatedTokens.toLocaleString('en-US')}</span> tokens
                </span>
                {result.truncatedPreview && (
                  <span className="text-[#7a4b12] font-semibold bg-[#fbeccf] border border-[#e7c98f] px-2 py-0.5 rounded-full">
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
              className="tm-console flex-1 p-5 text-xs leading-relaxed font-mono overflow-auto max-h-[680px] focus:outline-none focus-visible:ring-2 focus-visible:ring-amber-400/70 focus-visible:ring-inset"
            >
              {result.previewText}
            </pre>
          ) : (
            <div className="flex-1 flex flex-col items-center justify-center p-10 text-center space-y-4 bg-[radial-gradient(420px_220px_at_50%_38%,rgba(74,122,90,0.10),transparent_70%)]">
              <div className="relative">
                <div className="absolute inset-0 -z-10 rounded-full bg-emerald-900/10 blur-2xl" aria-hidden="true" />
                <TreeEmblem className="w-24 h-24 opacity-95 drop-shadow-[0_10px_12px_rgba(35,48,42,0.25)]" />
              </div>
              <div className="space-y-1.5 max-w-md">
                <p className="text-sm font-bold text-stone-900">
                  اختر مجلداً لإنشاء شجرة الملفات
                </p>
                <p className="text-xs text-stone-600 leading-relaxed">
                  اضغط على «اختيار مجلد» في الأعلى، ثم «إنشاء الشجرة» لعرض
                  الهيكل ونسخه أو حفظه بصيغة txt.
                </p>
              </div>
              <button
                type="button"
                onClick={() => inputRef.current?.click()}
                className="tm-btn-soft inline-flex items-center gap-2 px-4 py-2.5 text-xs font-semibold rounded-xl whitespace-nowrap shrink-0 cursor-pointer"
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
