export const PREVIEW_CHARS = 30_000;
export const MAX_TOTAL_CHARS = 8_000_000;
export const MAX_CLIPBOARD_CHARS = 400_000;

export const SKIP_DIRS = new Set([
  '.git',
  'node_modules',
  'build',
  '.gradle',
  '__pycache__',
  '.idea',
  '.cxx',
  'dist',
]);

export const TEXT_EXTENSIONS = new Set([
  'java',
  'kt',
  'kts',
  'c',
  'h',
  'cpp',
  'hpp',
  'cc',
  'cs',
  'py',
  'js',
  'ts',
  'xml',
  'json',
  'md',
  'txt',
  'sh',
  'bat',
  'gradle',
  'yml',
  'yaml',
  'html',
  'css',
  'cfg',
  'ini',
  'properties',
  'cmake',
  'rs',
  'go',
  'toml',
  'mk',
  's',
  'sql',
  'csv',
]);

export interface TreeOptions {
  showSize: boolean;
  skipHeavy: boolean;
  includeContent: boolean;
  maxDepth: number;
  maxKb: number;
}

export interface TreeResult {
  fullText: string;
  previewText: string;
  dirCount: number;
  fileCount: number;
  charCount: number;
  estimatedTokens: number;
  truncatedPreview: boolean;
}

interface DirNode {
  name: string;
  dirs: Map<string, DirNode>;
  files: Array<{
    name: string;
    relPath: string;
    ext: string;
    size: number;
    file: File;
  }>;
}

export function formatBytes(bytes: number): string {
  if (bytes < 1024) return `${bytes}B`;
  if (bytes < 1024 * 1024) return `${Math.floor(bytes / 1024)}KB`;
  return `${(bytes / 1048576).toFixed(1)}MB`;
}

function getExtension(name: string): string {
  const dot = name.lastIndexOf('.');
  if (dot >= 0 && dot < name.length - 1) {
    return name.slice(dot + 1).toLowerCase();
  }
  return 'none';
}

function createDirNode(name: string): DirNode {
  return {
    name,
    dirs: new Map(),
    files: [],
  };
}

export async function buildTreeFromFiles(
  fileList: File[],
  options: TreeOptions
): Promise<TreeResult> {
  if (fileList.length === 0) {
    throw new Error('No files found in the selected folder.');
  }

  const firstPath = fileList[0].webkitRelativePath || fileList[0].name;
  const rootName = firstPath.includes('/')
    ? firstPath.split('/')[0] || 'root'
    : 'root';

  const root = createDirNode(rootName);

  for (const file of fileList) {
    const rel = file.webkitRelativePath || `${rootName}/${file.name}`;
    const parts = rel.split('/').filter(Boolean);
    const segments = parts[0] === rootName ? parts.slice(1) : parts;
    if (segments.length === 0) continue;

    let current = root;
    for (let i = 0; i < segments.length - 1; i++) {
      const dirName = segments[i];
      let next = current.dirs.get(dirName);
      if (!next) {
        next = createDirNode(dirName);
        current.dirs.set(dirName, next);
      }
      current = next;
    }

    const fileName = segments[segments.length - 1];
    const relPath = segments.join('/');
    current.files.push({
      name: fileName,
      relPath,
      ext: getExtension(fileName),
      size: file.size,
      file,
    });
  }

  let dirCount = 0;
  let fileCount = 0;
  const treeLines: string[] = [`${rootName}/ (dir)`];
  const collectedFiles: Array<{
    relPath: string;
    ext: string;
    size: number;
    file: File;
  }> = [];

  function walk(node: DirNode, depth: number, indent: string) {
    if (depth > options.maxDepth) return;

    const sortedDirs = Array.from(node.dirs.values()).sort((a, b) =>
      a.name.localeCompare(b.name, undefined, { sensitivity: 'base' })
    );
    const sortedFiles = [...node.files].sort((a, b) =>
      a.name.localeCompare(b.name, undefined, { sensitivity: 'base' })
    );

    for (const dir of sortedDirs) {
      dirCount++;
      if (options.skipHeavy && SKIP_DIRS.has(dir.name)) {
        treeLines.push(`${indent}${dir.name}/ (dir, skipped)`);
        continue;
      }
      treeLines.push(`${indent}${dir.name}/ (dir)`);
      walk(dir, depth + 1, `${indent}  `);
    }

    for (const f of sortedFiles) {
      fileCount++;
      const sizePart = options.showSize ? `, ${formatBytes(f.size)}` : '';
      treeLines.push(`${indent}${f.name} (file, ${f.ext}${sizePart})`);
      collectedFiles.push({
        relPath: f.relPath,
        ext: f.ext,
        size: f.size,
        file: f.file,
      });
    }
  }

  walk(root, 1, '  ');

  const chunks: string[] = [
    `# Tree: ${rootName}  (dirs: ${dirCount}, files: ${fileCount})\n\n${treeLines.join('\n')}\n`,
  ];
  let totalLength = chunks[0].length;

  if (options.includeContent) {
    const header = '\n\n# ===== FILE CONTENTS =====\n';
    chunks.push(header);
    totalLength += header.length;

    const maxBytes = options.maxKb * 1024;
    for (const entry of collectedFiles) {
      if (totalLength > MAX_TOTAL_CHARS) {
        const stopMsg = '\n[stopped: output size limit reached]\n';
        chunks.push(stopMsg);
        totalLength += stopMsg.length;
        break;
      }
      if (!TEXT_EXTENSIONS.has(entry.ext) || entry.size > maxBytes) {
        continue;
      }
      try {
        const text = await entry.file.text();
        const block = `\n===== ${entry.relPath} =====\n${text}\n`;
        chunks.push(block);
        totalLength += block.length;
      } catch {
        // Ignore unreadable file entries
      }
    }
  }

  const fullText = chunks.join('');
  const truncatedPreview = fullText.length > PREVIEW_CHARS;
  const previewText = truncatedPreview
    ? `${fullText.slice(0, PREVIEW_CHARS)}\n\n... (preview only, save the file to get everything)`
    : fullText;

  return {
    fullText,
    previewText,
    dirCount,
    fileCount,
    charCount: fullText.length,
    estimatedTokens: Math.floor(fullText.length / 4),
    truncatedPreview,
  };
}
