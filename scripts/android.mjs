// Compila l'APK senza Gradle: aapt2 → kotlinc → R8 → zipalign → apksigner. In POSTA_ANDROID servono
// android.jar (platforms/android-36 dell'SDK), bt/ (build-tools 36), kotlinc/ e jdk/ (Java 17 o più nuovo).
// `compila` si ferma prima della firma, `firma` fa solo quella: su GitHub chi compila non vede le chiavi. Senza niente fa tutto.
import { execFileSync } from 'node:child_process'
import { randomBytes } from 'node:crypto'
import { chmodSync, copyFileSync, existsSync, mkdirSync, mkdtempSync, readdirSync, rmSync, writeFileSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join, resolve } from 'node:path'
import { canale, STRUMENTI, versione } from './canale.mjs'
const A = resolve(import.meta.dirname, '../android'), T = process.env.POSTA_ANDROID ?? join(STRUMENTI, 'android')
const O = mkdtempSync(join(tmpdir(), 'posta-apk-')), bt = join(T, 'bt'), jar = join(T, 'android.jar'), java = join(T, 'jdk/bin/java')
const run = (c, ...a) => execFileSync(c, a, { stdio: ['ignore', 'pipe', 'inherit'] })
const solo = process.argv[2], U = resolve(A, '../uscita'), grezzo = join(U, 'da-firmare.apk'), version = versione('android'), code = (version + '.0').split('.').slice(0, 3).reduce((n, x) => n * 100 + Number(x), 0)
// 1.29 is 12900, newer than 0.40.0 (4000); treating it as 129 would block Android upgrades.
mkdirSync(U, { recursive: true })
try {
  if (solo !== 'firma') {
  for (const d of ['gen', 'classi', 'dex']) mkdirSync(join(O, d))
  run(join(bt, 'aapt2'), 'compile', '--dir', join(A, 'res'), '-o', join(O, 'res.zip'))
  run(join(bt, 'aapt2'), 'link', '-o', join(O, 'base.apk'), '-I', jar, '--manifest', join(A, 'AndroidManifest.xml'), '-A', join(A, 'assets'), '--java', join(O, 'gen'), '--proguard', join(O, 'manifesto.pro'), '--version-code', String(code), '--version-name', version, '--auto-add-overlay', join(O, 'res.zip'))
  const k = canale(), q = s => JSON.stringify(s ?? '')
  writeFileSync(join(O, 'gen/Channel.java'), `package it.posta.app;\nfinal class Channel { static final String BASE = ${q(k.POSTA_AGG_BASE)}, SIGNATURE = ${q(k.POSTA_AGG_SPKI)}; }\n`)
  const std = join(T, 'kotlinc/lib/kotlin-stdlib.jar')
  // Prima le due classi generate (R e Canale), poi il codice Kotlin che le usa.
  run(join(T, 'jdk/bin/javac'), '-Xlint:-options', '-source', '11', '-target', '11', '-encoding', 'UTF-8', '-classpath', jar, '-d', join(O, 'classi'), join(O, 'gen/it/posta/app/R.java'), join(O, 'gen/Channel.java'))
  run(java, '-Xmx1500m', '-cp', join(T, 'kotlinc/lib') + '/*', 'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-jdk', '-no-stdlib', '-no-reflect', '-jvm-target', '11', '-Xno-param-assertions', '-Xno-call-assertions', '-Xno-receiver-assertions',
    '-classpath', [jar, std, join(O, 'classi')].join(':'), '-d', join(O, 'kt'), join(A, 'kotlin'))
  // R8 toglie ciò che non si usa della libreria di Kotlin. I nomi restano, così un errore si capisce.
  // WebView trova Voice.postMessage per riflessione: senza il metodo e l'annotazione l'editor non comunica con l'app.
  writeFileSync(join(O, 'r8.pro'), '-dontobfuscate\n-keep class android.print.** { *; }\n-keepattributes RuntimeVisibleAnnotations\n-keep class it.posta.app.Editore$Voice { @android.webkit.JavascriptInterface <methods>; }\n-dontwarn kotlin.**\n-dontwarn org.jetbrains.annotations.**\n-assumenosideeffects class kotlin.jvm.internal.Intrinsics { static void check*(...); }\n')
  run('python3', '-I', '-c', "import sys,os,zipfile\nz=zipfile.ZipFile(sys.argv[1],'w')\nfor d in sys.argv[2:]:\n for r,_,f in os.walk(d):\n  for x in f:\n   if x.endswith('.class'): z.write(os.path.join(r,x),os.path.relpath(os.path.join(r,x),d))", join(O, 'app.jar'), join(O, 'classi'), join(O, 'kt'))
  run(java, '-Xmx1500m', '-cp', join(bt, 'lib/d8.jar'), 'com.android.tools.r8.R8', '--release', '--min-api', '29', '--lib', jar, '--pg-conf', join(O, 'r8.pro'), '--pg-conf', join(O, 'manifesto.pro'), '--output', join(O, 'dex'), join(O, 'app.jar'), std)
  run('python3', '-I', '-c', "import sys,zipfile; zipfile.ZipFile(sys.argv[1],'a',zipfile.ZIP_DEFLATED).write(sys.argv[2],'classes.dex')", join(O, 'base.apk'), join(O, 'dex/classes.dex'))
  run(join(bt, 'zipalign'), '-P', '16', '-f', '4', join(O, 'base.apk'), join(O, 'ok.apk'))
  copyFileSync(join(O, 'ok.apk'), grezzo)
  }
  if (solo === 'compila') { console.log(grezzo) } else {
  // La firma va conservata: senza la stessa chiave gli aggiornamenti non si installano sopra.
  const F = join(A, 'firma'), ks = join(F, 'posta.p12'), pw = join(F, 'password.txt')
  if (!existsSync(ks)) {
    if (process.env.CI) throw new Error('Manca la chiave in android/firma')
    mkdirSync(F, { recursive: true, mode: 0o700 }); writeFileSync(pw, randomBytes(24).toString('hex'), { mode: 0o600 })
    run(join(T, 'jdk/bin/keytool'), '-genkeypair', '-keystore', ks, '-storetype', 'PKCS12', '-storepass:file', pw, '-alias', 'posta', '-keyalg', 'RSA', '-keysize', '4096', '-validity', '10950', '-dname', 'CN=Posta'); chmodSync(ks, 0o600)
  }
  const apk = join(U, `Posta-${version}.apk`)
  run(java, '-jar', join(bt, 'lib/apksigner.jar'), 'sign', '--ks', ks, '--ks-pass', 'file:' + pw, '--ks-key-alias', 'posta', '--v4-signing-enabled', 'false', '--out', apk, grezzo); rmSync(grezzo)
  console.log(run(java, '-jar', join(bt, 'lib/apksigner.jar'), 'verify', '--verbose', '--min-sdk-version', '29', apk).toString().split('\n').slice(0, 5).join('\n'), '\n' + apk)
  }
} finally { rmSync(O, { recursive: true, force: true }) }
