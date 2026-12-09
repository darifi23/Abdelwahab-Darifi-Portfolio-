#!/usr/bin/env python3
"""Build the Abdelwahab Darifi Portfolio APK without Gradle (Gradle's daemon
protocol needs loopback TCP, which this VM blocks for JVM processes).

Pipeline: aapt2 compile/link -> javac -> d8 -> zipalign -> apksigner.
Same conventions as ~/workspace/balobali-apk/tools/build_manual_apk.py:
targetSdk 35, dex files STORED (uncompressed) so the runtime can mmap them,
dedicated release key (not the generic debug key).
"""
import os, shutil, subprocess, sys, zipfile

ROOT = os.path.expanduser('~/workspace/portfolio-apk')
TC = os.path.expanduser('~/workspace/balobali-apk/.toolchain')
SDK = os.path.join(TC, 'android-sdk')
BT = os.path.join(SDK, 'build-tools/35.0.1')
AAPT2 = os.path.join(BT, 'aapt2')
D8 = os.path.join(BT, 'd8')
ZIPALIGN = os.path.join(BT, 'zipalign')
APKSIGNER = os.path.join(BT, 'apksigner')
KEYTOOL = os.path.join(TC, 'jdk17/bin/keytool')
JAVAC = os.path.join(TC, 'jdk17/bin/javac')
ANDROID_JAR = os.path.join(SDK, 'platforms/android-35/android.jar')
BUILD = os.path.join(ROOT, '.build')
VERSION_CODE = os.environ.get('PORTFOLIO_VERSION_CODE', '1')
VERSION_NAME = os.environ.get('PORTFOLIO_VERSION_NAME', '1.0.0')
APK_NAME = os.environ.get('PORTFOLIO_APK_NAME', 'Abdelwahab-Darifi-Portfolio.apk')

def run(cmd, cwd=None):
    print('+ ' + ' '.join(cmd))
    e = dict(os.environ)
    e['JAVA_HOME'] = os.path.join(TC, 'jdk17')
    e['PATH'] = os.path.join(TC, 'jdk17/bin') + os.pathsep + e.get('PATH', '')
    r = subprocess.run(cmd, cwd=cwd, env=e, capture_output=True, text=True)
    if r.stdout:
        print(r.stdout[-3000:])
    if r.returncode != 0:
        print('FAILED:', ' '.join(cmd), file=sys.stderr)
        print(r.stderr[-5000:], file=sys.stderr)
        sys.exit(1)
    return r

for d in ('compiled', 'gen', 'classes', 'dex'):
    os.makedirs(os.path.join(BUILD, d), exist_ok=True)

# --- 1. aapt2 compile res ---
# NOTE: --dir takes the res ROOT (containing values/, layout/, mipmap-*/),
# not a single type dir — passing a type dir silently yields an empty zip.
compiled = [os.path.join(BUILD, 'compiled', 'res.zip')]
run([AAPT2, 'compile', '--dir', os.path.join(ROOT, 'res'), '-o', compiled[0]])
print(f'compiled res -> {compiled[0]} ({os.path.getsize(compiled[0])} bytes)')

# --- 2. aapt2 link ---
unsigned = os.path.join(BUILD, 'unsigned.apk')
link = [AAPT2, 'link', '-I', ANDROID_JAR,
        '--manifest', os.path.join(ROOT, 'AndroidManifest.xml'),
        '--auto-add-overlay',
        '--min-sdk-version', '22',
        '--target-sdk-version', '35',
        '--version-code', VERSION_CODE,
        '--version-name', VERSION_NAME,
        '--java', os.path.join(BUILD, 'gen'),
        '-A', os.path.join(ROOT, 'assets'),
        '-o', unsigned]
for c in compiled:
    link += ['-R', c]
run(link)
print('linked ->', unsigned, os.path.getsize(unsigned))

# --- 3. javac ---
java_sources = []
for dp, _dn, fn in os.walk(os.path.join(ROOT, 'src')):
    for f in fn:
        if f.endswith('.java'):
            java_sources.append(os.path.join(dp, f))
for dp, _dn, fn in os.walk(os.path.join(BUILD, 'gen')):
    for f in fn:
        if f.endswith('.java'):
            java_sources.append(os.path.join(dp, f))
print(f'{len(java_sources)} java sources')
run([JAVAC, '-source', '17', '-target', '17',
     '-cp', ANDROID_JAR, '-nowarn',
     '-d', os.path.join(BUILD, 'classes')] + java_sources)
nclass = sum(len(fs) for _dp, _dn, fs in os.walk(os.path.join(BUILD, 'classes'))
             for f in fs if f.endswith('.class'))
print('compiled classes:', nclass)

# --- 4. d8 ---
classes_jar = os.path.join(BUILD, 'classes.jar')
with zipfile.ZipFile(classes_jar, 'w', zipfile.ZIP_DEFLATED) as z:
    for dp, _dn, fn in os.walk(os.path.join(BUILD, 'classes')):
        for f in fn:
            p = os.path.join(dp, f)
            z.write(p, os.path.relpath(p, os.path.join(BUILD, 'classes')))
dex_out = os.path.join(BUILD, 'dex')
run([D8, '--lib', ANDROID_JAR, '--min-api', '22',
     '--output', dex_out, classes_jar])
print('dex files:', os.listdir(dex_out))

# --- 5. repackage with dex STORED (v1 BaloBali bug: compressed dex is
# rejected by the PackageInstaller on modern Android) ---
STORE = ('AndroidManifest.xml', 'resources.arsc')
repacked = os.path.join(BUILD, 'repacked.apk')
with zipfile.ZipFile(unsigned, 'r') as zin, \
        zipfile.ZipFile(repacked, 'w', zipfile.ZIP_DEFLATED) as zout:
    for item in zin.infolist():
        data = zin.read(item.filename)
        ct = zipfile.ZIP_STORED if item.filename in STORE else zipfile.ZIP_DEFLATED
        zout.writestr(item, data, compress_type=ct)
with zipfile.ZipFile(repacked, 'a') as z:
    for f in sorted(os.listdir(dex_out)):
        if f.endswith('.dex'):
            z.write(os.path.join(dex_out, f), f, compress_type=zipfile.ZIP_STORED)
aligned = os.path.join(BUILD, 'aligned.apk')
run([ZIPALIGN, '-f', '-p', '4', repacked, aligned])

# --- 6. sign with a dedicated release key ---
ks = os.path.join(BUILD, 'portfolio-release.keystore')
if not os.path.exists(ks):
    run([KEYTOOL, '-genkeypair', '-keystore', ks, '-alias', 'portfolio',
         '-keyalg', 'RSA', '-keysize', '2048', '-validity', '10000',
         '-storepass', 'portfolio-release', '-keypass', 'portfolio-release',
         '-dname', 'CN=Abdelwahab Darifi, O=Darifi, C=MA'])
final_apk = os.path.join(ROOT, APK_NAME)
run([APKSIGNER, 'sign', '--ks', ks, '--ks-pass', 'pass:portfolio-release',
     '--key-pass', 'pass:portfolio-release', '--out', final_apk, aligned])
print('APK:', final_apk, os.path.getsize(final_apk), 'bytes')
run([APKSIGNER, 'verify', '--verbose', final_apk])
run([AAPT2, 'dump', 'badging', final_apk])
print('BUILD DONE')
