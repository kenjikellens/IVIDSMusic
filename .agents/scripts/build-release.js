/**
 * IVIDS Music - Native Multiplatform Release Packager
 *
 * Updates version metadata in Gradle and Desktop platform services, runs unit tests,
 * compiles the universal Android APK (Mobile + TV) and Windows Desktop EXE/app-image,
 * and constructs an orphan Git tag containing only the 2 compiled binaries.
 *
 * Usage:
 *   node .agents/scripts/build-release.js <versionName> [versionCode] [--skip-commit]
 */

const fs = require('fs');
const path = require('path');
const { execFileSync, execSync } = require('child_process');

const ROOT_DIR = path.join(__dirname, '../..');
const COMPOSE_GRADLE_PATH = path.join(ROOT_DIR, 'composeApp/build.gradle.kts');
const DESKTOP_PLATFORM_PATH = path.join(
    ROOT_DIR,
    'composeApp/src/desktopMain/kotlin/com/kenjigames/ividsmusic/platform/PlatformServices.desktop.kt'
);

/** Runs a shell command synchronously from workspace root and returns success boolean. */
function runCommand(command, errorMessage) {
    console.log(`Running: ${command}`);
    try {
        execSync(command, { cwd: ROOT_DIR, stdio: 'inherit' });
        return true;
    } catch (error) {
        console.error(`\x1b[31m[Error] ${errorMessage}\x1b[0m`);
        return false;
    }
}

/** Captures trimmed stdout for an executable invocation in workspace root. */
function capture(command, args, input) {
    return execFileSync(command, args, {
        cwd: ROOT_DIR,
        encoding: 'utf8',
        input,
        stdio: [input !== undefined ? 'pipe' : 'ignore', 'pipe', 'pipe'],
    }).trim();
}

/** Checks if staged changes exist on the active git branch. */
function hasStagedChanges() {
    try {
        execSync('git diff --cached --quiet', { cwd: ROOT_DIR, stdio: 'ignore' });
        return false;
    } catch (_) {
        return true;
    }
}

/** Finds the newest file matching [ext] inside [dir], or returns null when absent. */
function findArtifactByExt(dir, ext) {
    if (!fs.existsSync(dir)) return null;
    const files = fs.readdirSync(dir).filter(name => name.toLowerCase().endsWith(ext));
    if (files.length === 0) return null;
    files.sort((a, b) => fs.statSync(path.join(dir, b)).mtimeMs - fs.statSync(path.join(dir, a)).mtimeMs);
    return path.join(dir, files[0]);
}

/** Copies a directory tree recursively cleanly replacing [dst]. */
function copyDirSync(src, dst) {
    fs.rmSync(dst, { recursive: true, force: true });
    fs.mkdirSync(dst, { recursive: true });
    for (const entry of fs.readdirSync(src, { withFileTypes: true })) {
        const srcPath = path.join(src, entry.name);
        const dstPath = path.join(dst, entry.name);
        if (entry.isDirectory()) {
            copyDirSync(srcPath, dstPath);
        } else {
            fs.copyFileSync(srcPath, dstPath);
        }
    }
}

/** Entrypoint updating KMP versions, compiling all targets, and building the orphan release tag. */
function main() {
    const args = process.argv.slice(2);
    const skipCommit = args.includes('--skip-commit');
    const positional = args.filter(a => !a.startsWith('--'));
    if (positional.length === 0 || args.includes('--help') || args.includes('-h')) {
        console.log('\n=== IVIDS Music Native Multiplatform Release Packager ===');
        console.log('Usage: node .agents/scripts/build-release.js <versionName> [versionCode] [--skip-commit]');
        process.exit(0);
    }

    const targetVersionName = positional[0].replace(/^v/, '');
    let targetVersionCode = positional[1] ? parseInt(positional[1], 10) : null;
    console.log(`\n[Release] Preparing native multiplatform release v${targetVersionName}...`);

    // 1. Sync versions in composeApp/build.gradle.kts and PlatformServices.desktop.kt
    if (fs.existsSync(COMPOSE_GRADLE_PATH)) {
        let gradleContent = fs.readFileSync(COMPOSE_GRADLE_PATH, 'utf8');
        const codeRegex = /versionCode\s*=\s*(\d+)/;
        const nameRegex = /versionName\s*=\s*"([^"]+)"/;
        const pkgVerRegex = /packageVersion\s*=\s*"([^"]+)"/;
        const codeMatch = gradleContent.match(codeRegex);
        if (codeMatch) {
            const currentCode = parseInt(codeMatch[1], 10);
            if (!targetVersionCode) {
                targetVersionCode = currentCode + 1;
            }
            gradleContent = gradleContent
                .replace(codeRegex, `versionCode = ${targetVersionCode}`)
                .replace(nameRegex, `versionName = "${targetVersionName}"`)
                .replace(pkgVerRegex, `packageVersion = "${targetVersionName}"`);
            fs.writeFileSync(COMPOSE_GRADLE_PATH, gradleContent, 'utf8');
            console.log(`Updated composeApp/build.gradle.kts (versionCode=${targetVersionCode}, version="${targetVersionName}").`);
        }
    }

    if (fs.existsSync(DESKTOP_PLATFORM_PATH)) {
        let desktopContent = fs.readFileSync(DESKTOP_PLATFORM_PATH, 'utf8');
        const fallbackRegex = /(System\.getProperty\("jpackage\.app-version"\)\?\.takeIf\s*\{\s*it\.isNotBlank\(\)\s*\}\s*\?:\s*)"([^"]+)"/;
        if (fallbackRegex.test(desktopContent)) {
            desktopContent = desktopContent.replace(fallbackRegex, `$1"${targetVersionName}"`);
            fs.writeFileSync(DESKTOP_PLATFORM_PATH, desktopContent, 'utf8');
            console.log(`Updated PlatformServices.desktop.kt fallback to "${targetVersionName}".`);
        }
    }

    if (!skipCommit) {
        runCommand(
            'git add composeApp/build.gradle.kts composeApp/src/desktopMain/kotlin/com/kenjigames/ividsmusic/platform/PlatformServices.desktop.kt',
            'Failed to stage version updates'
        );
        if (hasStagedChanges()) {
            runCommand(`git commit -m "chore: bump version configurations to v${targetVersionName}"`, 'Failed to commit version updates');
        }
    }

    // 2. Run verification tests & build Universal Android APK + Desktop distributable + EXE installer
    const gradleCmd = process.platform === 'win32' ? 'cmd /c gradlew.bat' : './gradlew';
    if (!runCommand(
        `${gradleCmd} :core:domain:jvmTest :core:data:jvmTest :core:player:jvmTest :composeApp:desktopTest :composeApp:assembleRelease :composeApp:createDistributable :composeApp:packageExe --console=plain`,
        'Gradle verification or release compilation failed'
    )) {
        process.exit(1);
    }

    // 3. Locate compiled artifacts and copy to root & dist/IVIDSMusic_PC
    const androidSource = findArtifactByExt(path.join(ROOT_DIR, 'composeApp/build/outputs/apk/release'), '.apk');
    const pcExeSource = findArtifactByExt(path.join(ROOT_DIR, 'composeApp/build/compose/binaries/main/exe'), '.exe');
    const pcDistAppDir = path.join(ROOT_DIR, 'composeApp/build/compose/binaries/main/app/IVIDS Music');

    if (!androidSource || !pcExeSource) {
        console.error('\x1b[31m[Error] Missing Universal Android APK or Windows EXE artifact.\x1b[0m');
        process.exit(1);
    }

    const rootApk = path.join(ROOT_DIR, 'IVIDSMusic.apk');
    const rootPc = path.join(ROOT_DIR, 'IVIDSMusic.exe');
    fs.copyFileSync(androidSource, rootApk);
    fs.copyFileSync(pcExeSource, rootPc);
    if (fs.existsSync(pcDistAppDir)) {
        copyDirSync(pcDistAppDir, path.join(ROOT_DIR, 'dist/IVIDSMusic_PC'));
    }
    fs.rmSync(path.join(ROOT_DIR, 'composeApp/build/compose/binaries/main/exe'), { recursive: true, force: true });
    fs.rmSync(path.join(ROOT_DIR, 'composeApp/build/compose/binaries/main/app'), { recursive: true, force: true });
    fs.rmSync(path.join(ROOT_DIR, 'composeApp/build/outputs/apk'), { recursive: true, force: true });
    fs.rmSync(path.join(ROOT_DIR, '../ividsmusic_release_temp'), { recursive: true, force: true });

    // 4. Create isolated orphan commit & annotated tag (keeps source code out of tag and avoids GitHub's 100 MB Git blob limit)
    const releaseManifest = [
        `IVIDS Music v${targetVersionName}`,
        '',
        'Compiled release binaries are attached as GitHub Release assets:',
        '- IVIDSMusic.apk (Universal Android Mobile & Android TV)',
        '- IVIDSMusic.exe (Windows Desktop Installer)',
        '',
    ].join('\n');
    const blobManifest = capture('git', ['hash-object', '-w', '--stdin'], releaseManifest);
    const treeInput = `100644 blob ${blobManifest}\tRELEASE.md\n`;
    const treeHash = capture('git', ['mktree'], treeInput);
    const commitHash = capture('git', ['commit-tree', treeHash, '-m', `Release v${targetVersionName}`]);
    const tagName = `v${targetVersionName}`;
    try {
        capture('git', ['tag', '-d', tagName]);
    } catch (_) {}
    capture('git', ['tag', '-a', tagName, commitHash, '-m', `Release ${tagName}`]);

    console.log(`\n=== RELEASE PREPARATION COMPLETE ===`);
    console.log(`Tag ${tagName} created cleanly pointing to orphan binary tree ${treeHash}.`);
    console.log(`Publish with: node .agents/scripts/publish-release.js ${tagName} [--push-main]\n`);
}

main();
