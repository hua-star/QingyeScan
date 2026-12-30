"""Offline build using Android SDK 35. Keep your own signing key outside the project."""
from pathlib import Path
import os, subprocess, zipfile, getpass, secrets
base=Path(__file__).resolve().parent
os.chdir(base)
sdk=Path(os.environ["ANDROID_HOME"])
tools=sdk/"build-tools"/"35.0.0"
java=Path(os.environ["JAVA_HOME"])/"bin"
android=sdk/"platforms"/"android-35"/"android.jar"
out=base/"build"
out.mkdir(exist_ok=True)
ext=".exe" if os.name=="nt" else ""
aapt=tools/("aapt2"+ext)
def run(*args):
    subprocess.run([str(x) for x in args],check=True)
run(aapt,"compile","--dir","res","-o",out/"res.zip")
with zipfile.ZipFile("deps/pdfbox.aar") as pdf:
    pdf.extract("classes.jar",out/"pdfbox")
run(aapt,"link","-o",out/"base.apk","--manifest","AndroidManifest.xml","--version-code","4","--version-name","1.3.0","-I",android,"-A","assets",out/"res.zip")
with zipfile.ZipFile("deps/onnx.aar") as z:
    z.extract("classes.jar",out)
libs=[out/"classes.jar",base/"deps/zxing.jar",base/"deps/zip4j.jar",out/"pdfbox/classes.jar"]
cls=out/"classes"
cls.mkdir(exist_ok=True)
for f in cls.rglob("*.class"):f.unlink()
run(java/("javac"+ext),"-encoding","UTF-8","-source","8","-target","8","-bootclasspath",android,"-cp",os.pathsep.join(str(x) for x in libs+[tools/"core-lambda-stubs.jar"]),"-d",cls,*Path("src").rglob("*.java"))
with zipfile.ZipFile(out/"app.jar","w") as z:
    for f in cls.rglob("*.class"):z.write(f,f.relative_to(cls).as_posix())
run(java/("java"+ext),"-Xmx850m","-cp",tools/"lib/d8.jar","com.android.tools.r8.D8","--min-api","26","--lib",android,"--output",out,out/"app.jar",*libs)
with zipfile.ZipFile(out/"base.apk","a",zipfile.ZIP_DEFLATED,compresslevel=5) as z,zipfile.ZipFile("deps/onnx.aar") as a:
    # Preserve forward slashes in both ZIP headers on Windows.
    with zipfile.ZipFile("deps/pdfbox.aar") as pdf:
        for entry in pdf.namelist():
            if entry.startswith("assets/") and not entry.endswith("/"):
                z.writestr(entry,pdf.read(entry))
    z.write(out/"classes.dex","classes.dex")
    for n in a.namelist():
        if n.startswith("jni/") and n.endswith(".so"):z.writestr("lib/"+n[4:],a.read(n))
run(tools/("zipalign"+ext),"-f","-p","4",out/"base.apk",out/"aligned.apk")
key=Path(os.environ.get("SCAN_KEY",out/"local.p12"))
if "SCAN_PASS" not in os.environ:
    if "SCAN_KEY" in os.environ:os.environ["SCAN_PASS"]=getpass.getpass("Signing key password: ")
    else:
        pw=out/"local-password"
        if not pw.exists():pw.write_text(secrets.token_urlsafe(28))
        os.environ["SCAN_PASS"]=pw.read_text().strip()
if not key.exists():
    run(java/("keytool"+ext),"-genkeypair","-keystore",key,"-storepass:env","SCAN_PASS","-keypass:env","SCAN_PASS","-alias","qingye","-keyalg","RSA","-keysize","3072","-validity","10000","-dname","CN=Qingye Local Android")
sign=[java/("java"+ext),"-jar",tools/"lib/apksigner.jar"]
run(*sign,"sign","--ks",key,"--ks-pass","env:SCAN_PASS","--out",out/"Qingye.apk",out/"aligned.apk")
run(*sign,"verify","--verbose",out/"Qingye.apk")
with zipfile.ZipFile(out/"Qingye.apk") as z:
    bad=z.testzip()
    if bad: raise RuntimeError("APK check failed: "+bad)
    if z.getinfo("resources.arsc").compress_type: raise RuntimeError("Resource table must be uncompressed")
run(tools/("zipalign"+ext),"-c","4",out/"Qingye.apk")
print(out/"Qingye.apk")
