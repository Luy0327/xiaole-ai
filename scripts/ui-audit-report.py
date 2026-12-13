"""Archive one completed UI render run and its matching debug build."""

import csv
from datetime import datetime
import hashlib
import html
import json
from pathlib import Path
import shutil
import subprocess
import xml.etree.ElementTree as ET


ROOT = Path(__file__).resolve().parents[1]
BUILD = ROOT / 'app/build'
REPORT = BUILD / 'reports/ui-audit'


def digest(path):
    with path.open('rb') as stream:
        return hashlib.file_digest(stream, 'sha256').hexdigest()


def rows(name):
    with (REPORT / name).open(encoding='utf-8') as stream:
        return list(csv.DictReader(stream, delimiter='\t', quoting=csv.QUOTE_NONE))


def main():
    results = BUILD / 'test-results/testDebugUnitTest'
    catalog = ET.parse(next(results.glob('TEST-*.UiRouteRenderCatalogTest.xml'))).getroot()
    suites = [ET.parse(path).getroot() for path in results.glob('TEST-*.xml')]
    if any(int(s.get(k, 0)) for s in suites for k in ('failures', 'errors', 'skipped')):
        raise ValueError('Resolve failed or skipped tests before archiving')
    if int(catalog.get('tests', 0)) < 3:
        raise ValueError('Run the full route catalog before archiving')
    if (REPORT / 'render-failures.txt').read_text().strip():
        raise ValueError('Render failures remain')
    index = rows('render-index.tsv')
    colors = rows('render-colors.tsv')
    geometry = rows('render-geometry.tsv')
    scroll = rows('render-scroll.tsv')
    views = {(r['route'], r['configuration']): r['evidence'] for r in index}
    routes = sorted({key[0] for key in views})
    variants = ['light', 'dark', 'narrow130']
    if len(routes) != 43 or len(views) != len(index) or set(views) != {(r, v) for r in routes for v in variants}:
        raise ValueError('Missing or repeated route configuration')
    apk_dir = BUILD / 'outputs/apk/debug'
    metadata = json.loads((apk_dir / 'output-metadata.json').read_text())
    apk = apk_dir / metadata['elements'][0]['outputFile']
    sha = digest(apk)
    target = BUILD / 'reports' / ('ui-audit-' + sha[:12])
    target.mkdir(exist_ok=True)
    paths = [REPORT / p for p in views.values()] + list(REPORT.glob('render-*'))
    widths = (599, 600, 679, 680, 839, 840, 900, 1024, 1039, 1040)
    paths += [REPORT / f'windows/chat-{width}.png' for width in widths]
    paths += [REPORT / r['evidence'] for r in scroll if r['viewport'] != 'initial']
    started = min(datetime.fromisoformat(s.attrib['timestamp']).timestamp() for s in suites)
    if any(not path.is_file() or path.stat().st_mtime < started for path in paths):
        raise ValueError('Missing or stale image or report')
    interactions = sorted(p for p in REPORT.glob('*.png') if p.stat().st_mtime >= started)
    paths += interactions
    manifest = {'apk': apk.name, 'sha256': sha, 'version': metadata['elements'][0]['versionName'],
                'commit': subprocess.check_output(['git', 'rev-parse', 'HEAD'], cwd=ROOT, text=True).strip(),
                'sources': {str(p.relative_to(ROOT)): digest(p) for p in sorted((ROOT / 'app/src').rglob('*'))
                            if p.is_file() and p.suffix in ('.kt', '.xml')}, 'reports': {}}
    for path in paths:
        name = path.relative_to(REPORT)
        (target / name).parent.mkdir(exist_ok=True, parents=True)
        shutil.copy2(path, target / name)
        manifest['reports'][str(name)] = digest(path)
    shutil.copy2(apk, target / apk.name)
    for xml in results.glob('TEST-*.xml'):
        (target / 'tests').mkdir(exist_ok=True)
        shutil.copy2(xml, target / 'tests' / xml.name)
        manifest['reports']['tests/' + xml.name] = digest(xml)
    (target / 'manifest.json').write_text(json.dumps(manifest, indent=2))
    page = ['''<!doctype html><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
        <title>小乐 UI 渲染核对</title><style>body{max-width:1140px;margin:auto;padding:16px;font:16px system-ui;background:#f8f6f4;color:#292524}
        section{display:grid;grid-template-columns:repeat(3,1fr);gap:10px}img{width:100%;border-radius:12px}code{overflow-wrap:anywhere}
        article{margin:32px 0}a{color:#90381c}small{display:block}</style><h1>小乐 UI 渲染核对</h1>
        <p>Robolectric Android 36 原生光栅，降低透明度。依次为浅色 360dp、深色 360dp、窄屏 320dp 与 130% 字号。点击图片查看原图。</p>''',
        f'<p>{len(views)} 张首屏图，{len(colors)} 条文字样本。布局溢出标记含有意省略和可滚动输入，需结合画面核对。</p>',
        f'<code>{sha}</code> · <a href="manifest.json">证据清单</a> · <a href="render-geometry.tsv">布局</a> · <a href="render-colors.tsv">颜色</a> · <a href="render-scroll.tsv">滚动记录</a>',
        '<h2>聊天窗口宽度</h2><p>' + ' · '.join(
            f'<a href="windows/chat-{width}.png">{width}dp</a>' for width in widths) + '</p>',
        '<p>对比度与溢出统计仅覆盖首屏采样。滚动截图按实际位移标注，末端位置由滚动语义报告。</p>']
    page.append(f'<details><summary>交互及组件截图（{len(interactions)} 张）</summary><section>')
    for image in interactions:
        src = html.escape(image.name)
        page.append(f'<a href="{src}"><img src="{src}" alt="{src}" loading="lazy"><small>{src}</small></a>')
    page.append('</section></details>')
    for route in routes:
        page.append(f'<article><h2>{html.escape(route)}</h2><section>')
        for variant in variants:
            src = html.escape(views[route, variant])
            samples = [float(r['contrast_estimate']) for r in colors if (r['route'], r['configuration']) == (route, variant)]
            overflow = sum(r['overflow'] == 'true' for r in geometry if (r['route'], r['configuration']) == (route, variant))
            lowest = f'{min(samples):.2f}' if samples else '无样本'
            page.append(f'<div><a href="{src}"><img loading="lazy" src="{src}" alt="{route} {variant}"></a>'
                        f'<small>最低对比度 {lowest} · 溢出标记 {overflow}</small></div>')
        page.append('</section>')
        for row in scroll:
            if row['route'] != route or row['viewport'] == 'initial':
                continue
            status = '无位移' if row['before'] == row['after'] else (
                '已到底' if float(row['after']) >= float(row['max']) else '部分滚动')
            page.append(f'<a href="{html.escape(row["evidence"])}">{html.escape(row["viewport"])} · {status}</a> '
                        f'({row["before"]} → {row["after"]} / {row["max"]})<br>')
        page.append('</article>')
    (target / 'index.html').write_text('\n'.join(page), encoding='utf-8')
    print(target / 'index.html')


if __name__ == '__main__':
    main()
