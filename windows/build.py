"""Windows x64. Run with a JDK 17 and WiX 3.14 on PATH. No admin rights required."""
import sys,os,subprocess,urllib.request,hashlib,zipfile,shutil
from pathlib import Path
os.chdir(Path(__file__).resolve().parent)
build=Path('build')
lib=build/'lib'
payload=build/'payload'
for p in [lib,payload,build/'classes',build/'out']:p.mkdir(exist_ok=True,parents=True)
def run(*args):subprocess.run([str(x) for x in args],check=True)
def download(name,path,digest):
    f=lib/name
    if not f.exists():
        urllib.request.urlretrieve('https://repo.maven.apache.org/maven2/'+path,f)
    if hashlib.sha256(f.read_bytes()).hexdigest()!=digest:raise ValueError('Invalid file: '+name)
download('pdf.jar','org/apache/pdfbox/pdfbox-app/3.0.7/pdfbox-app-3.0.7.jar','bf70b90aca964bda6f1438d7b87d6f99cfaa9912ba6fcebc0541d9d90ee5ef54')
download('onnx.jar','com/microsoft/onnxruntime/onnxruntime/1.22.0/onnxruntime-1.22.0.jar','41bb3b51b6a2e489cd39f538d5a1c74e4333845ab1ccad63e752b6f19ebeee45')
base=Path('../android')
src=base/'src/io/qingye/scan'
shared=['Vision','Reader','Exports','DocumentTone','PageGrid','ScanPage','TextFlow']
run('javac','-encoding','UTF-8','--release','17','-cp',str(lib/'*'),'-d',build/'classes',*(src/(n+'.java') for n in shared),'Desktop.java')
run('jar','--create','--file',payload/'desktop.jar','--main-class','io.qingye.scan.Desktop','-C',build/'classes','.')
shutil.copyfile(lib/'pdf.jar',payload/'pdf.jar')
with zipfile.ZipFile(lib/'onnx.jar') as full,zipfile.ZipFile(payload/'onnx.jar','w',zipfile.ZIP_DEFLATED) as z:
    for n in full.namelist():
        if 'ai/onnxruntime/native/' in n and '/win-x64/' not in n:continue
        z.writestr(n,full.read(n))
assets=payload/'assets'
assets.mkdir(exist_ok=True)
for f in (base/'assets').iterdir():
    if f.name.startswith(('LICENSE','NOTICE','ink','ch_PP','page-grid','chars.txt')):shutil.copyfile(f,assets/f.name)
if '--check' in sys.argv:
    run('java','-Djava.awt.headless=true','-cp',str(payload/'*'),'io.qingye.scan.Desktop','--check')
    sys.exit()
out=build/'out'
opts=['--name','Qingye','--app-version','1.3.0','--vendor','Qingye','--dest',out]
run('jpackage','--type','app-image',*opts,'--input',payload,'--main-jar','desktop.jar','--main-class','io.qingye.scan.Desktop','--add-modules','java.desktop,java.logging,java.xml,java.naming,java.management,jdk.unsupported,jdk.charsets,jdk.crypto.ec','--java-options','-Xmx1400m','--java-options','-Dfile.encoding=UTF-8')
if '--portable' not in sys.argv:
    run('jpackage','--type','msi',*opts,'--app-image',out/'Qingye','--win-per-user-install','--win-shortcut','--win-menu','--win-upgrade-uuid','6f6ce2ea-87d9-41e6-b93c-15766ccdd051')
