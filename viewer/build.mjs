import { copyFile, mkdir, readFile } from 'node:fs/promises';
import { build } from 'esbuild';

// The 3MF loader bundles a copy of fflate from the Three.js package.
const threeLicense = (await readFile('node_modules/three/LICENSE', 'utf8')).trim();
const license = threeLicense.replace(
  /^(Copyright .+)$/m,
  '$1\nCopyright (c) 2026 Arjun Barrett (fflate 0.8.3)',
);

await mkdir('dist', { recursive: true });

await Promise.all([
  copyFile('src/index.html', 'dist/index.html'),
  copyFile('src/viewer.css', 'dist/viewer.css'),
  build({
    entryPoints: ['src/viewer.js'],
    outfile: 'dist/viewer.js',
    bundle: true,
    format: 'esm',
    minify: true,
    target: 'chrome120',
    legalComments: 'inline',
    banner: { js: '/*!\n' + license + '\n*/' },
  }),
]);
