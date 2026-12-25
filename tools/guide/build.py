"""Build the portable bilingual reference. Requires Python 3.9+ only."""
import argparse
import base64
import html
import json
from pathlib import Path
import re

HERE = Path(__file__).resolve().parent
PROJECT = HERE.parent.parent
DOCS = PROJECT / 'docs'
EXAMPLES = PROJECT / 'examples'


def style(text):
    text = html.escape(text)
    text = re.sub(r'\*\*(.+?)\*\*', r'<strong>\1</strong>', text)
    text = re.sub(r'`([^`]+)`', r'<code>\1</code>', text)
    return re.sub(r'\[([^\]]+)\]\(north-ridge\.csv\)',
                  r'<a href="#csv" data-file="north-ridge.csv">\1</a>', text)


def reference(language):
    suffix = '.ru' if language == 'ru' else ''
    catalog = json.loads((DOCS / f'nodes{suffix}.json').read_text(encoding='utf-8'))
    guide = (DOCS / f'Guide-1.6.{language}.md').read_text(encoding='utf-8')
    content = {'nodes': catalog['types'], 'common': catalog['common'],
               'steps': [], 'tasks': [], 'examples': [], 'limits': []}
    for line in guide.splitlines():
        if line.startswith('## '):
            section = line[3:]
            if not content['steps']:
                content['intro'] = section
            continue
        if line.startswith('1. ') or re.match(r'^[234]\. ', line):
            content['steps'].append(style(line[3:]))
        if line.startswith('| ['):
            title, path, text = re.fullmatch(
                r'\| \[(.+?)\]\(\.\./examples/([^/]+)\) \| (.+) \|', line
            ).groups()
            assert (EXAMPLES / path).is_file()
            content['examples'].append([title, path, style(text)])
        if re.match(r'\| \d+ \| ', line):
            number, title, text = line[2:-2].split(' | ')
            assert int(number) == len(content['tasks']) + 1
            content['tasks'].append([title, style(text)])
        if line.startswith('- '):
            content['limits'].append(style(line[2:]))
    assert len(content['tasks']) == 23 and len(content['examples']) == 6
    assert len(content['steps']) == 4 and len(content['limits']) >= 7
    assert len(catalog['types']) == 161 and catalog['version'] == '1.6'
    return content


def packed(path):
    return base64.b64encode(path.read_bytes()).decode('ascii')


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('output', type=Path)
    parser.add_argument('--film', type=Path, help='Optional silent North Ridge MP4')
    args = parser.parse_args()
    if args.output.suffix.lower() != '.html':
        parser.error('Choose an .html filename')
    records = {lang: reference(lang) for lang in ['ru', 'en']}
    assert records['ru']['nodes'].keys() == records['en']['nodes'].keys()
    files = [EXAMPLES / f for _, f, _ in records['en']['examples']]
    files += [DOCS / 'north-ridge.csv', PROJECT / 'SKILL.md', PROJECT / 'SKILL.ru.md',
              DOCS / 'nodes.json', DOCS / 'nodes.ru.json']
    content = {'data': records, 'files': {p.name: packed(p) for p in files}}
    template = (HERE / 'reader.html').read_text(encoding='utf-8')
    content['poster'] = packed(DOCS / 'north-ridge.png')
    if args.film:
        content['film'] = packed(args.film)
    raw = json.dumps(content, ensure_ascii=False, separators=(',', ':')).replace('<', r'\u003c')
    assert template.count('@@TOUCHSENSOR@@') == 1
    args.output.parent.mkdir(exist_ok=True, parents=True)
    args.output.write_text(template.replace('@@TOUCHSENSOR@@', raw), encoding='utf-8')
    print('Wrote', args.output, args.output.stat().st_size, 'bytes')


if __name__ == '__main__':
    main()

