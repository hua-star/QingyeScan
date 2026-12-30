"""Build on Windows x64 (JDK 17 + WiX 3.14) or macOS (JDK 17)."""
import sys,os,subprocess,urllib.request,hashlib,zipfile,shutil,struct,platform,uuid
from pathlib import Path
os.chdir(Path(__file__).resolve().parent)
mac=sys.platform=='darwin'
test='--test-profile' in sys.argv
version='1.4.0'
name='QingyeSetupTest' if test else 'Qingye'
arch='aarch64' if platform.machine().lower() in ('arm64','aarch64') else 'x64'
native='osx-'+arch if mac else 'win-x64'
build=Path('build')
lib=build/'lib'
payload=build/('payload-'+native)
classes=build/('classes-'+native)
icons=build/'icons'
out=build/('test-out' if test else 'release')/version
for p in [lib,payload,classes,icons,out]:p.mkdir(exist_ok=True,parents=True)
for c in classes.rglob('*.class'):c.unlink()
def run(*args):subprocess.run([str(x) for x in args],check=True)
def download(name,path,digest):
    f=lib/name
    if not f.exists():
        urllib.request.urlretrieve('https://repo.maven.apache.org/maven2/'+path,f)
    if hashlib.sha256(f.read_bytes()).hexdigest()!=digest:raise ValueError('Invalid file: '+name)
download('pdf.jar','org/apache/pdfbox/pdfbox-app/3.0.7/pdfbox-app-3.0.7.jar','bf70b90aca964bda6f1438d7b87d6f99cfaa9912ba6fcebc0541d9d90ee5ef54')
download('onnx.jar','com/microsoft/onnxruntime/onnxruntime/1.22.0/onnxruntime-1.22.0.jar','41bb3b51b6a2e489cd39f538d5a1c74e4333845ab1ccad63e752b6f19ebeee45')
download('flatlaf.jar','com/formdev/flatlaf/3.6.2/flatlaf-3.6.2.jar','32c79dee6d51341a3f8603598415841b4461fe535de2c34bcc8ee40e91e72267')
base=Path('../android')
src=base/'src/io/qingye/scan'
shared=['Vision','Reader','Exports','DocumentTone','PageGrid','ScanPage','TextFlow']
desktop=['Desktop','DesktopCheck','PhotoEditor','LetterPatch','PrintMatch','WordImport','Installation']
run('javac','-encoding','UTF-8','--release','17','-cp',str(lib/'*'),'-d',classes,*(src/(n+'.java') for n in shared),*(n+'.java' for n in desktop))
run('jar','--create','--file',payload/'desktop.jar','--main-class','io.qingye.scan.Desktop','-C',classes,'.')
for jar in ['pdf.jar','flatlaf.jar']:shutil.copyfile(lib/jar,payload/jar)
with zipfile.ZipFile(lib/'onnx.jar') as full,zipfile.ZipFile(payload/'onnx.jar','w',zipfile.ZIP_DEFLATED) as z:
    for n in full.namelist():
        if 'ai/onnxruntime/native/' in n and ('/'+native+'/' not in n or '.dSYM' in n or n.endswith('.pdb')):continue
        z.writestr(n,full.read(n))
assets=payload/'assets'
assets.mkdir(exist_ok=True)
for f in (base/'assets').iterdir():
    if f.name.startswith(('LICENSE','NOTICE','ink','ch_PP','page-grid','chars.txt')) and f.name!='NOTICE.print':shutil.copyfile(f,assets/f.name)
run('java','-Djava.awt.headless=true','Brand.java',icons)
def icon(size):return (icons/f'{size}.png').read_bytes()
(assets/'logo.png').write_bytes(icon(256))
ico=[16,32,48,64,128,256]
head=struct.pack('<HHH',0,1,len(ico))
data=b''
for size in ico:
    png=icon(size)
    head+=struct.pack('<BBBBHHII',size%256,size%256,0,0,1,32,len(png),6+len(ico)*16+len(data))
    data+=png
(icons/'logo.ico').write_bytes(head+data)
blocks=b''
for key,size in [('icp4',16),('icp5',32),('icp6',64),('ic07',128),('ic08',256),('ic09',512),('ic10',1024)]:
    blocks+=key.encode()+struct.pack('>I',len(icon(size))+8)+icon(size)
(icons/'logo.icns').write_bytes(b'icns'+struct.pack('>I',len(blocks)+8)+blocks)
if '--check' in sys.argv:
    run('java','-Djava.awt.headless=true','-Dfile.encoding=UTF-8','-cp',str(payload/'*'),'io.qingye.scan.Desktop','--check')
    sys.exit()
opts=['--name',name,'--app-version',version,'--vendor','Qingye','--dest',out]
image=out/(name+'.app' if mac else name)
if image.exists():
    old=build/('previous-'+uuid.uuid4().hex)
    if image.resolve().parent!=out.resolve():raise ValueError('unexpected build path')
    image.rename(old)
run('jpackage','--type','app-image',*opts,'--input',payload,'--main-jar','desktop.jar','--main-class','io.qingye.scan.Desktop',
    '--icon',icons/('logo.icns' if mac else 'logo.ico'),
    '--add-modules','java.desktop,java.logging,java.xml,java.naming,java.management,jdk.unsupported,jdk.charsets,jdk.crypto.ec,java.prefs,java.sql',
    '--java-options','-Xmx1400m','--java-options','-Dfile.encoding=UTF-8','--java-options','-Dqingye.product='+name,
    *(['--mac-package-identifier','io.qingye.scan'] if mac else []))
if '--portable' not in sys.argv:
    if mac:
        run('jpackage','--type','dmg',*opts,'--app-image',image,'--icon',icons/'logo.icns')
    else:
        run('jpackage','--type','msi',*opts,'--app-image',image,'--win-per-user-install','--win-shortcut','--win-shortcut-prompt','--win-dir-chooser',
            '--win-menu','--win-menu-group',name,'--win-help-url','https://github.com/hua-star/QingyeScan',
            '--win-upgrade-uuid','eee54ec6-1435-4539-9995-32a7bd5dfaff' if test else '6f6ce2ea-87d9-41e6-b93c-15766ccdd051')
