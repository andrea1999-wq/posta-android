// Builds the APK without Gradle: aapt2 → kotlinc → R8 → zipalign → apksigner. POSTA_ANDROID must contain
// android.jar (platforms/android-36 of the SDK), bt/ (build-tools 36), kotlinc/ and jdk/ (Java 17 or newer).
// `compila` (build) stops before signing, `firma` (sign) does only that: on GitHub whoever builds never sees the keys.
// With neither, it does everything.
import { execFileSync } from 'node:child_process';
import { randomBytes } from 'node:crypto';
import {
  chmodSync,
  copyFileSync,
  existsSync,
  mkdirSync,
  mkdtempSync,
  readdirSync,
  rmSync,
  writeFileSync,
} from 'node:fs';
import { tmpdir } from 'node:os';
import { join, resolve } from 'node:path';
import { channel, TOOLS, versionOf } from './canale.mjs';
const A = resolve(import.meta.dirname, '../android'),
  T = process.env.POSTA_ANDROID ?? join(TOOLS, 'android');
const O = mkdtempSync(join(tmpdir(), 'posta-apk-')),
  bt = join(T, 'bt'),
  jar = join(T, 'android.jar'),
  java = join(T, 'jdk/bin/java');
const run = (c, ...a) => execFileSync(c, a, { stdio: ['ignore', 'pipe', 'inherit'] });
const only = process.argv[2],
  U = resolve(A, '../uscita'),
  rawText = join(U, 'da-firmare.apk'),
  version = versionOf('android'),
  code = (version + '.0')
    .split('.')
    .slice(0, 3)
    .reduce((n, x) => n * 100 + Number(x), 0);
// 1.29 is 12900, newer than 0.40.0 (4000); treating it as 129 would block Android upgrades.
mkdirSync(U, { recursive: true });
try {
  if (only !== 'firma') {
    for (const d of ['gen', 'classi', 'dex']) mkdirSync(join(O, d));
    run(join(bt, 'aapt2'), 'compile', '--dir', join(A, 'res'), '-o', join(O, 'res.zip'));
    run(
      join(bt, 'aapt2'),
      'link',
      '-o',
      join(O, 'base.apk'),
      '-I',
      jar,
      '--manifest',
      join(A, 'AndroidManifest.xml'),
      '-A',
      join(A, 'assets'),
      '--java',
      join(O, 'gen'),
      '--proguard',
      join(O, 'manifesto.pro'),
      '--version-code',
      String(code),
      '--version-name',
      version,
      '--auto-add-overlay',
      join(O, 'res.zip'),
    );
    const k = channel(),
      q = (s) => JSON.stringify(s ?? '');
    writeFileSync(
      join(O, 'gen/Channel.java'),
      `package it.posta.app;\nfinal class Channel { static final String BASE = ${q(k.POSTA_UPDATE_BASE)}, SIGNATURE = ${q(k.POSTA_UPDATE_SPKI)}; }\n`,
    );
    const std = join(T, 'kotlinc/lib/kotlin-stdlib.jar');
    // First the two generated classes (R and Channel), then the Kotlin code that uses them.
    run(
      join(T, 'jdk/bin/javac'),
      '-Xlint:-options',
      '-source',
      '11',
      '-target',
      '11',
      '-encoding',
      'UTF-8',
      '-classpath',
      jar,
      '-d',
      join(O, 'classi'),
      join(O, 'gen/it/posta/app/R.java'),
      join(O, 'gen/Channel.java'),
    );
    run(
      java,
      '-Xmx1500m',
      '-cp',
      join(T, 'kotlinc/lib') + '/*',
      'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler',
      '-no-jdk',
      '-no-stdlib',
      '-no-reflect',
      '-jvm-target',
      '11',
      '-Xno-param-assertions',
      '-Xno-call-assertions',
      '-Xno-receiver-assertions',
      '-classpath',
      [jar, std, join(O, 'classi')].join(':'),
      '-d',
      join(O, 'kt'),
      join(A, 'kotlin'),
    );
    // R8 removes what isn't used of Kotlin's library. Names stay, so an error can be understood. WebView finds
    // Voice.postMessage by reflection: without the method and the annotation the editor can't talk to the app.
    writeFileSync(
      join(O, 'r8.pro'),
      '-dontobfuscate\n-keep class android.print.** { *; }\n-keepattributes RuntimeVisibleAnnotations\n-keep class it.posta.app.EditorView$Voice { @android.webkit.JavascriptInterface <methods>; }\n-dontwarn kotlin.**\n-dontwarn org.jetbrains.annotations.**\n-assumenosideeffects class kotlin.jvm.internal.Intrinsics { static void check*(...); }\n',
    );
    run(
      'python3',
      '-I',
      '-c',
      "import sys,os,zipfile\nz=zipfile.ZipFile(sys.argv[1],'w')\nfor d in sys.argv[2:]:\n for r,_,f in os.walk(d):\n  for x in f:\n   if x.endswith('.class'): z.write(os.path.join(r,x),os.path.relpath(os.path.join(r,x),d))",
      join(O, 'app.jar'),
      join(O, 'classi'),
      join(O, 'kt'),
    );
    run(
      java,
      '-Xmx1500m',
      '-cp',
      join(bt, 'lib/d8.jar'),
      'com.android.tools.r8.R8',
      '--release',
      '--min-api',
      '29',
      '--lib',
      jar,
      '--pg-conf',
      join(O, 'r8.pro'),
      '--pg-conf',
      join(O, 'manifesto.pro'),
      '--output',
      join(O, 'dex'),
      join(O, 'app.jar'),
      std,
    );
    run(
      'python3',
      '-I',
      '-c',
      "import sys,zipfile; zipfile.ZipFile(sys.argv[1],'a',zipfile.ZIP_DEFLATED).write(sys.argv[2],'classes.dex')",
      join(O, 'base.apk'),
      join(O, 'dex/classes.dex'),
    );
    // The private networks (posta-tunnel): built before, by posta-windows/tunnel/build.sh, one for each kind of phone.
    const N = process.env.POSTA_TUNNEL_LIBS ?? join(U, 'tunnel');
    for (const abi of ['arm64-v8a', 'armeabi-v7a', 'x86_64']) {
      const lib = join(N, abi, 'libposta-tunnel.so');
      if (!existsSync(lib)) throw new Error(`Manca ${lib}`);
      run(
        'python3',
        '-I',
        '-c',
        "import sys,zipfile; zipfile.ZipFile(sys.argv[1],'a',zipfile.ZIP_DEFLATED,compresslevel=9).write(sys.argv[2],sys.argv[3])",
        join(O, 'base.apk'),
        lib,
        `lib/${abi}/libposta-tunnel.so`,
      );
    }
    run(join(bt, 'zipalign'), '-P', '16', '-f', '4', join(O, 'base.apk'), join(O, 'ok.apk'));
    copyFileSync(join(O, 'ok.apk'), rawText);
  }
  if (only === 'compila') {
    console.log(rawText);
  } else {
    // The signature must be kept: without the same key updates don't install over the app.
    const F = join(A, 'firma'),
      ks = join(F, 'posta.p12'),
      pw = join(F, 'password.txt');
    if (!existsSync(ks)) {
      if (process.env.CI) throw new Error('Manca la chiave in android/firma');
      mkdirSync(F, { recursive: true, mode: 0o700 });
      writeFileSync(pw, randomBytes(24).toString('hex'), { mode: 0o600 });
      run(
        join(T, 'jdk/bin/keytool'),
        '-genkeypair',
        '-keystore',
        ks,
        '-storetype',
        'PKCS12',
        '-storepass:file',
        pw,
        '-alias',
        'posta',
        '-keyalg',
        'RSA',
        '-keysize',
        '4096',
        '-validity',
        '10950',
        '-dname',
        'CN=Posta',
      );
      chmodSync(ks, 0o600);
    }
    const apk = join(U, `Posta-${version}.apk`);
    run(
      java,
      '-jar',
      join(bt, 'lib/apksigner.jar'),
      'sign',
      '--ks',
      ks,
      '--ks-pass',
      'file:' + pw,
      '--ks-key-alias',
      'posta',
      '--v4-signing-enabled',
      'false',
      '--out',
      apk,
      rawText,
    );
    rmSync(rawText);
    console.log(
      run(java, '-jar', join(bt, 'lib/apksigner.jar'), 'verify', '--verbose', '--min-sdk-version', '29', apk)
        .toString()
        .split('\n')
        .slice(0, 5)
        .join('\n'),
      '\n' + apk,
    );
  }
} finally {
  rmSync(O, { recursive: true, force: true });
}
