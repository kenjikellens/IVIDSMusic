/**
 * IVIDS Music - Scoped GitHub Release Publisher
 *
 * Publishes an already-created orphan release tag without guessing whether
 * main should also be pushed.
 *
 * Usage:
 *   node .agents/scripts/publish-release.js v0.3.1
 *   node .agents/scripts/publish-release.js v0.3.1 --notes-file notes.md --push-main
 */

const fs = require('fs');
const os = require('os');
const path = require('path');
const { execFileSync, spawnSync } = require('child_process');

const ROOT_DIR = path.join(__dirname, '../..');
const ASSET_NAMES = [
    'IVIDSMusic.apk',
    'IVIDSMusic.exe',
];

function run(command, args, options = {}) {
    const printable = [command, ...args].join(' ');
    console.log(`Running: ${printable}`);
    const result = spawnSync(command, args, {
        cwd: ROOT_DIR,
        stdio: 'inherit',
        shell: false,
        ...options,
    });

    if (result.status !== 0) {
        process.exit(result.status || 1);
    }
}

function capture(command, args) {
    return execFileSync(command, args, {
        cwd: ROOT_DIR,
        encoding: 'utf8',
        stdio: ['ignore', 'pipe', 'pipe'],
    }).trim();
}

function ensureCommand(command, args) {
    try {
        execFileSync(command, args, { cwd: ROOT_DIR, stdio: 'ignore' });
    } catch (error) {
        console.error(`[Error] Required command failed: ${command} ${args.join(' ')}`);
        process.exit(1);
    }
}

function ensureTag(tagName) {
    try {
        capture('git', ['rev-parse', '--verify', `${tagName}^{tag}`]);
    } catch (error) {
        console.error(`[Error] Annotated release tag '${tagName}' does not exist locally.`);
        console.error('Run node .agents/scripts/build-release.js <versionName> first.');
        process.exit(1);
    }
}

function ensureOrphanTag(tagName) {
    const files = capture('git', ['ls-tree', '--name-only', tagName])
        .split(/\r?\n/)
        .filter(Boolean);
    if (files.includes('composeApp') || files.includes('core')) {
        console.error(`[Error] Tag '${tagName}' appears to contain source code instead of an isolated release manifest.`);
        process.exit(1);
    }
}

function ensureRootAssetsExist() {
    for (const assetName of ASSET_NAMES) {
        const assetPath = path.join(ROOT_DIR, assetName);
        if (!fs.existsSync(assetPath)) {
            console.error(`[Error] Missing release asset at workspace root: ${assetPath}`);
            console.error('Run node .agents/scripts/build-release.js <versionName> first.');
            process.exit(1);
        }
    }
    return ASSET_NAMES.map(assetName => path.join(ROOT_DIR, assetName));
}

/** Builds default fallback markdown release notes when no external `--notes-file` is provided. */
function releaseNotes(versionName) {
    return [
        `## IVIDS Music ${versionName}`,
        '',
        'Native Kotlin & Compose Multiplatform release featuring adaptive Mobile, Android TV, and Windows Desktop experiences.',
        '',
        '### Distribution Assets',
        '- `IVIDSMusic.apk` (Universal Android Mobile & Android TV Native Compose APK)',
        '- `IVIDSMusic.exe` (Windows Desktop Standalone Directly Runnable Executable)',
    ].join('\n');
}

/** Resolves `--notes-file <path>` argument from CLI flags when provided. */
function parseNotesFileArg(args) {
    const idx = args.indexOf('--notes-file');
    if (idx === -1 || idx + 1 >= args.length) return null;
    return path.resolve(ROOT_DIR, args[idx + 1]);
}

function main() {
    const args = process.argv.slice(2);
    const customNotesPath = parseNotesFileArg(args);
    const notesFlagIdx = args.indexOf('--notes-file');
    const versionArg = args.find((arg, idx) => !arg.startsWith('--') && idx !== notesFlagIdx + 1);
    const pushMain = args.includes('--push-main');

    const wantsHelp = args.includes('--help') || args.includes('-h');
    if (!versionArg || wantsHelp) {
        console.log('Usage:');
        console.log('  node .agents/scripts/publish-release.js v0.3.1');
        console.log('  node .agents/scripts/publish-release.js v0.3.1 --notes-file notes.md --push-main');
        process.exit(wantsHelp ? 0 : 1);
    }

    const tagName = versionArg.startsWith('v') ? versionArg : `v${versionArg}`;
    const versionName = tagName.replace(/^v/, 'v');
    const title = `Release ${tagName}`;
    const tempNotesPath = path.join(os.tmpdir(), `ividsmusic-${tagName}-release-notes.md`);
    let resolvedNotesPath = tempNotesPath;
    let ownsNotesFile = true;

    ensureCommand('gh', ['--version']);
    ensureTag(tagName);
    ensureOrphanTag(tagName);

    if (customNotesPath && fs.existsSync(customNotesPath)) {
        resolvedNotesPath = customNotesPath;
        ownsNotesFile = false;
    } else {
        fs.writeFileSync(tempNotesPath, releaseNotes(versionName), 'utf8');
    }
    const assetPaths = ensureRootAssetsExist();

    if (pushMain) {
        run('git', ['push', 'origin', 'main']);
    } else {
        console.log('Skipping main push because --push-main was not provided.');
    }

    run('git', ['push', 'origin', tagName]);
    run('gh', [
        'release',
        'create',
        tagName,
        ...assetPaths,
        '--title',
        title,
        '--notes-file',
        resolvedNotesPath,
    ]);

    if (ownsNotesFile) {
        fs.rmSync(tempNotesPath, { force: true });
    }

    console.log(`Published ${title}.`);
}

main();
