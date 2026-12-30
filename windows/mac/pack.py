"""From windows/ run python build.py --check then python mac/pack.py (Go 1.22+).
Ships one self-contained Finder app per CPU. ZIP entries preserve Unix executable modes."""
from pathlib import Path
import os,sys,tarfile,zipfile,subprocess,plistlib,hashlib,urllib.request,struct
os.chdir(Path(__file__).resolve().parent.parent)
root=Path("build")
lib=root/"lib"
payload=root/"payload-win-x64"
out=root/"mac"
out.mkdir(exist_ok=True)
version="1.4.0"
dest="Qingye.app/Contents/"
for machine,goarch,cpu,sha in [
 ("aarch64","arm64",0x100000c,"398046289ca1acef2d3800d74c55a31f08b2fee32a17ee7c1c4e4ad7489f8311"),
 ("x64","amd64",0x1000007,"5b92ba9954ca63470e896cb50acd17c94dc95d03208803617d04dc53ea2c845b")]:
    runtime=lib/f"OpenJDK17U-jre_{machine}_mac_hotspot_17.0.21.1_2.tar.gz"
    if not runtime.exists():
        urllib.request.urlretrieve("https://github.com/adoptium/temurin17-binaries/releases/download/jdk-17.0.21.1%2B2/"+runtime.name,runtime)
    assert hashlib.sha256(runtime.read_bytes()).hexdigest()==sha
    exe=out/("Qingye-"+machine)
    subprocess.run(["go","build","-trimpath","-buildvcs=false","-ldflags=-s -w","-o",str(exe),"mac/launcher.go"],
                   check=True,env={**os.environ,"GOOS":"darwin","GOARCH":goarch,"CGO_ENABLED":"0"})
    ort=out/("onnx-"+machine+".jar")
    with zipfile.ZipFile(lib/"onnx.jar") as src, zipfile.ZipFile(ort,"w",zipfile.ZIP_DEFLATED) as j:
        for n in src.namelist():
            if 'ai/onnxruntime/native/' in n and (f'/osx-{machine}/' not in n or '.dSYM' in n):continue
            j.writestr(n,src.read(n))
    path=out/f"Qingye-{version}-macOS-{'arm64' if goarch=='arm64' else 'x64'}.zip"
    with zipfile.ZipFile(path,"w",zipfile.ZIP_DEFLATED) as z:
        def emit(n,b,mode=0o644):
            zi=zipfile.ZipInfo(dest+n)
            zi.create_system=3
            zi.external_attr=((0o100000|mode)<<16)
            zi.compress_type=zipfile.ZIP_DEFLATED
            z.writestr(zi,b)
        emit("Info.plist",plistlib.dumps(dict(CFBundleDevelopmentRegion="zh_CN",CFBundleDisplayName="青页扫描",
            CFBundleName="Qingye",CFBundleExecutable="Qingye",CFBundlePackageType="APPL",CFBundleIconFile="logo.icns",
            CFBundleIdentifier="io.qingye.scan",CFBundleShortVersionString=version,CFBundleVersion=version,
            LSMinimumSystemVersion="12.0",NSHighResolutionCapable=True)))
        emit("MacOS/Qingye",exe.read_bytes(),0o755)
        emit("Resources/logo.icns",(root/"icons/logo.icns").read_bytes())
        for folder in payload.rglob("*"):
            if folder.is_file() and folder.name!="onnx.jar":
                emit("Resources/app/"+folder.relative_to(payload).as_posix(),folder.read_bytes())
        emit("Resources/app/onnx.jar",ort.read_bytes())
        with tarfile.open(runtime) as t:
            for entry in t:
                if entry.isdir():continue
                assert entry.isfile() and entry.name.startswith("jdk-17.0.21.1+2-jre/Contents/") and ".." not in entry.name
                emit("Resources/runtime/"+entry.name.split("/",1)[1],t.extractfile(entry).read(),entry.mode&0o777)
    with zipfile.ZipFile(path) as z,zipfile.ZipFile(ort) as j:
        assert z.testzip() is None
        for n in ["MacOS/Qingye","Resources/runtime/Contents/Home/bin/java"]:
            assert (z.getinfo(dest+n).external_attr>>16)&0o111
            assert struct.unpack_from("<II",z.read(dest+n))==(0xfeedfacf,cpu)
        for n in ["libonnxruntime4j_jni.dylib","libonnxruntime.dylib"]:
            assert struct.unpack_from("<II",j.read(f"ai/onnxruntime/native/osx-{machine}/"+n))==(0xfeedfacf,cpu)
        assert z.read(dest+"Resources/app/desktop.jar")== (payload/"desktop.jar").read_bytes()
        print("PASS", path, "runtime, launcher, JNI architecture, permissions, CRC and app",flush=True)
