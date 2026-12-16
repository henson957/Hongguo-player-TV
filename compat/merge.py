# SPDX-License-Identifier: GPL-3.0-only
"""Keep the API 19 runtime in classes.dex and retain the AGP resource table verbatim."""
from pathlib import Path
import re
import struct
from zipfile import ZipFile, ZIP_DEFLATED

def classes(dex):
    if dex[:8]!=b'dex\n035\0':
        raise ValueError("Expected a DEX 035 file")
    word=lambda off:struct.unpack_from('<I',dex,off)[0]
    types=word(68)
    strings=word(60)
    for i in range(word(96)):
        type_index=word(word(100)+i*32)
        index=word(types+4*type_index)
        start=word(strings+4*index)
        while dex[start]&128: start+=1
        yield dex[start+1:dex.index(b'\0',start+1)]

def check(condition, problem):
    if not condition:
        raise ValueError(problem)


def check_resources(build, names):
    # Release builds shorten file paths. Verify the IDs used by the manifest
    # against the final resource table and follow its actual file references.
    table = (build / 'release-resources.txt').read_text(encoding='utf-8-sig')
    linked = set((build / 'linked.txt').read_text(encoding='utf-8-sig').splitlines())
    for key in ('mipmap/app_icon', 'mipmap/bao_art', 'drawable/tv_banner',
                'style/AppTheme', 'string/app_name', 'xml/network_security_config'):
        entry = re.search(r'^ +resource (0x[0-9a-f]+) ' + re.escape(key) + r' *$', table, re.M)
        check(entry and f'dev.local.hongguotv:{key} = {entry[1]}' in linked,
              f'Release resource missing or renumbered: {key}')
        if key.startswith(('mipmap/', 'drawable/', 'xml/')):
            block = re.split(r'^ +(?:resource|type) ', table[entry.end():], maxsplit=1, flags=re.M)[0]
            paths = re.findall(r'\(file\) (res/\S+)', block)
            check(paths and all(path in names for path in paths), f'Missing release files for {key}')


def merge():
    base = Path(__file__).resolve().parent
    build = base / 'build'
    apk = base.parent / 'app/build/outputs/apk/release/app-release.apk'
    apk_dex = re.compile(r'classes(\d*)\.dex')
    signature = re.compile(r'META-INF/(?:MANIFEST\.MF|[^/]+\.(?:SF|RSA|EC|DSA))', re.I)
    prefix = b'Ldev/local/hongguotv/'
    mapping = (build / 'mapping.txt').read_text(encoding='utf-8')
    relocated = re.search(r'^okhttp3\.internal\.publicsuffix\.PublicSuffixDatabase -> ([^:]+):$', mapping, re.M)
    check(relocated, 'Missing OkHttp 3 mapping')
    suffix = relocated[1].rsplit('.', 1)[0].replace('.', '/') + '/publicsuffixes.gz'
    check(suffix.startswith('dev/local/hongguotv/'), 'OkHttp 3 was not isolated')
    with ZipFile(build / 'code.zip') as code, ZipFile(apk) as modern, ZipFile(build / 'resources.apk') as linked, \
            ZipFile(build / 'unsigned.apk', 'w', compression=ZIP_DEFLATED, compresslevel=9) as out:
        check([s for s in code.namelist() if apk_dex.fullmatch(s)] == ['classes.dex'], 'Legacy code must fit one DEX')
        primary = code.read('classes.dex')
        seen = set(classes(primary))
        for name in (b'MainActivity;', b'legacy/MainActivity;', b'legacy/PlayerActivity;'):
            check(prefix + name in seen, f'Missing primary class {name!r}')
        check(b'dev.local.hongguotv.ModernActivity' in primary, 'Launcher target missing')
        check(b'Ldev/local/hongguotv/ModernActivity;' not in primary, 'Launcher referenced the modern class directly')
        print(f'Primary DEX contains {len(seen)} classes')
        out.writestr('AndroidManifest.xml', linked.read('AndroidManifest.xml'))
        out.writestr('classes.dex', primary)
        out.writestr('org/conscrypt/conscrypt.properties', code.read('org/conscrypt/conscrypt.properties'))
        out.writestr(suffix, code.read('okhttp3/internal/publicsuffix/publicsuffixes.gz'))
        for abi in ('armeabi-v7a', 'arm64-v8a', 'x86', 'x86_64'):
            lib = abi + '/libconscrypt_jni.so'
            out.write(build / 'conscrypt/jni' / lib, 'lib/' + lib)
        for item in modern.infolist():
            name = item.filename
            if name == 'AndroidManifest.xml' or signature.fullmatch(name):
                continue
            data = modern.read(item)
            match = apk_dex.fullmatch(name)
            if match:
                definitions = set(classes(data))
                overlap = seen & definitions
                check(not overlap, f'Conflicting classes in {name}: {list(overlap)[:10]}')
                seen.update(definitions)
                name = 'classes' + str(int(match[1] or '1') + 1) + '.dex'
            out.writestr(name, data, compress_type=item.compress_type)
        for name in (b'ModernActivity;', b'PlayerActivity;', b'TvApplication;'):
            check(prefix + name in seen, f'Missing modern class {name!r}')
        names = set(out.namelist())
        check(len(names) == len(out.namelist()), 'Duplicate APK entries')
        check_resources(build, names)
        check('assets/ui/brand.jpg' in names, 'Missing sidebar artwork')
        check('assets/ca-bundle.pem' in names and 'assets/pinyin.tsv' in names, 'Missing offline assets')
        check('okhttp3/internal/publicsuffix/publicsuffixes.gz' in names, 'Missing modern suffix data')
        print(f'All {len(seen)} classes unique, both network libraries isolated')


if __name__ == '__main__':
    merge()
