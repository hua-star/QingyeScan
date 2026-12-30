"""Desktop verification. Run build.py once before starting."""
import os, subprocess, shutil, sys, zipfile, urllib.request
from pathlib import Path

root = Path(__file__).resolve().parents[1]
os.chdir(root)
work = root/"build"/"testing"
work.mkdir(parents=True, exist_ok=True)
exe = ".exe" if os.name == "nt" else ""
jdk = Path(os.environ["JAVA_HOME"])/"bin"
java, javac = [jdk/(name+exe) for name in ("java", "javac")]
def run(*args):
    subprocess.run([str(x) for x in args], check=True)
def fetch(url, target):
    if not target.exists():
        print("Downloading",url)
        part=target.with_suffix(".part")
        urllib.request.urlretrieve(url,part)
        part.replace(target)
maven = "https://repo.maven.apache.org/maven2/"
ort = work/"onnx.jar"
fetch(maven+"com/microsoft/onnxruntime/onnxruntime/1.22.0/onnxruntime-1.22.0.jar",ort)
src = Path("src/io/qingye/scan")
run(javac, "-encoding", "UTF-8", "-cp", ort, "-d", work, *(src/(name+".java") for name in ("Vision","Reader","Exports","DocumentTone","PageGrid","ScanPage","TextFlow")),"tests/Check.java")
run(java, "-Dfile.encoding=UTF-8", "-cp", os.pathsep.join([str(work),str(ort)]), "io.qingye.scan.Check")
if "--android" not in sys.argv:
    raise SystemExit(0)
assert (root/"build/Qingye.apk").exists(), "Run build.py before Android tests"
deps=work/"deps"
deps.mkdir(exist_ok=True)
if not list(deps.glob("robolectric-4*.jar")):
    mvn=shutil.which("mvn")
    if not mvn: raise RuntimeError("Maven is needed for --android")
    run(mvn, "-B", "-Dmaven.repo.local="+str(work/"m2"), "-f", "tests/pom.xml", "dependency:copy-dependencies", "-DoutputDirectory="+str(deps))
ver="15-robolectric-12650502-i7"
file="android-all-instrumented-"+ver+".jar"
fetch(maven+"org/robolectric/android-all-instrumented/"+ver+"/"+file,deps/file)
for aar in deps.glob("*.aar"):
    with zipfile.ZipFile(aar) as z:aar.with_suffix(".jar").write_bytes(z.read("classes.jar"))
sdk=Path(os.environ["ANDROID_HOME"])/"platforms"/"android-35"/"android.jar"
cp=os.pathsep.join(map(str,[work,"build/classes","build/pdfbox/classes.jar","deps/*",ort,deps/"*"]))
run(javac,"-encoding","UTF-8","-cp",cp+os.pathsep+str(sdk),"-d",work,"tests/ScanTest.java")
run(java,"--add-opens=java.base/java.io=ALL-UNNAMED","-Xmx720m","-Dfile.encoding=UTF-8",
    "-Drobolectric.offline=true","-Drobolectric.dependency.dir="+str(deps),"-Duser.home="+str(work),
    "-cp",cp,"org.junit.runner.JUnitCore","io.qingye.scan.ScanTest")
