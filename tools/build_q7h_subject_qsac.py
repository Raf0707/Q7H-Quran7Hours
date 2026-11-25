#!/usr/bin/env python3
"""Convert licensed QSAC v1.0 thematic tags into the native Q7H reference-only TSV.
No Quran translations are redistributed. Run on developer PC; network only when explicitly run without --csv.
"""
import argparse, csv, io, pathlib, sys, urllib.request, re
from collections import defaultdict

URL = 'https://raw.githubusercontent.com/dev-ahmadbilal/quran-semantic-annotation-corpus/master/data/qsac-dataset.csv'
SOURCE = 'QSAC v1.0 · Ahmad Bilal (CC BY 4.0)'
COUNTS = (7,286,200,176,120,165,206,75,129,109,123,111,43,52,99,128,111,110,98,135,112,78,118,64,77,227,93,88,69,60,34,30,73,54,45,83,182,88,75,85,54,53,89,59,37,35,38,29,18,45,60,49,62,55,78,96,29,22,24,13,14,11,11,18,12,12,30,52,52,44,28,28,20,56,40,31,50,40,46,42,29,19,36,25,22,17,19,26,30,20,15,21,11,8,8,19,5,8,8,11,11,8,3,9,5,4,7,3,6,3,5,4,5,6)
# Searchable Russian aliases for common tags; preserve original name for all labels.
ALIASES = {'Tawheed':'Единобожие', 'Shirk':'Многобожие', 'Faith':'Вера', 'Disbelief':'Неверие', 'Hypocrisy':'Лицемерие', 'Supplication':'Дуа (мольба)', 'Trust in Allah':'Упование на Аллаха', 'Divine Mercy':'Милость Аллаха', 'Divine Justice':'Справедливость Аллаха', 'Divine Knowledge':'Знание Аллаха', 'Divine Power':'Могущество Аллаха', 'Divine Will':'Воля Аллаха', 'Divine Punishment':'Наказание Аллаха', 'Divine Reward':'Вознаграждение', 'Divine Signs':'Знамения Аллаха', 'Names and Attributes of Allah':'Имена и качества Аллаха', 'Worship of Allah Alone':'Поклонение одному Аллаху', 'Praising Allah':'Восхваление Аллаха', 'Lordship of Allah':'Господство Аллаха', 'Guidance from Allah':'Наставление Аллаха', 'The Straight Path':'Прямой путь', 'Patience':'Терпение', 'Gratitude':'Благодарность', 'Repentance':'Покаяние', 'Forgiveness':'Прощение', 'Obligatory Prayer':'Намаз', 'Reckoning':'Расчёт', 'Resurrection':'Воскресение', 'Description of Paradise':'Описание Рая', 'Description of Hellfire':'Описание Ада', 'Rewards of Paradise':'Награды Рая', 'Musa':'Муса', 'Ibrahim':'Ибрахим', 'Isa':'Иса', 'Nuh':'Нух', 'Yusuf':'Юсуф', 'Adam':'Адам', 'Role of Prophets':'Роль пророков', 'Divine Books':'Священные Писания', 'Belief in the Unseen':'Вера в сокровенное', 'Lying':'Ложь', 'Arrogance':'Высокомерие', 'Diseases of the Heart':'Болезни сердца', 'Provision from Allah':'Удел от Аллаха', 'Spending in the Way of Allah':'Расходование на пути Аллаха', 'Guidance of the Quran':'Руководство Корана', 'Divine Origin of the Quran':'Божественное происхождение Корана', 'Creation of Humans':'Сотворение человека', 'Misguidance':'Заблуждение', 'Parables and Similitudes (Mathal)':'Притчи и сравнения', 'Consciousness of Allah':'Богобоязненность', 'Wahy':'Откровение', 'Muqattaat':'Разрозненные буквы'}

def map_ref(s, a):
    # The inspected QSAC v1.0 has basmala as 1:1; Q7H uses al-hamdu as 1:1.
    if s != 1: return [(s,a)]
    if a == 1: return []  # introductory basmala, not a numbered Q7H verse
    if a == 7: return [(1,6),(1,7)]  # source final verse is split in Q7H
    return [(1,a-1)]

def normalize_arabic(value):
    return re.sub(r'[^\u0621-\u063a\u0641-\u064a]', '', value)

def convert(text, aliases):
    # Only strip initial comment lines; preserve multi-line quoted CSV cells.
    lines = text.lstrip('\ufeff').splitlines(keepends=True)
    while lines and (lines[0].startswith('#') or not lines[0].strip()): lines.pop(0)
    reader = csv.DictReader(io.StringIO(''.join(lines), newline=''))
    if not {'surah','ayah','arabic','tags'}.issubset(reader.fieldnames or []):
        raise ValueError('Unexpected QSAC CSV schema')
    seen=set(); grouped=defaultdict(set); fatiha={}
    for row in reader:
        s,a=int(row['surah']),int(row['ayah'])
        if not (1<=s<=114 and 1<=a<=COUNTS[s-1]) or (s,a) in seen:
            raise ValueError(f'Invalid or duplicate source verse {s}:{a}')
        seen.add((s,a))
        if s==1: fatiha[a]=normalize_arabic(row['arabic'])
        tags=[t.strip() for t in row['tags'].split('|') if t.strip()]
        if not tags: raise ValueError(f'Missing tags for {s}:{a}')
        for tag in tags:
            if any(c in tag for c in '\t\r\n'): raise ValueError('Invalid topic title')
            grouped[tag].update(map_ref(s,a))
    expected={(s,a) for s,n in enumerate(COUNTS,1) for a in range(1,n+1)}
    if seen!=expected: raise ValueError(f'Incomplete corpus: {len(seen)} / 6236 source verses')
    if not (fatiha[1].startswith('بسمالله') and fatiha[2].startswith('الحمدلله') and fatiha[7].startswith('صراطالذين')):
        raise ValueError('Unexpected Fatiha numbering; refusing automatic remapping')
    covered=set().union(*grouped.values())
    if covered!=expected: raise ValueError('Remapped corpus does not cover all Q7H verses')
    out=['# QSAC v1.0, Ahmad Bilal, CC BY 4.0 https://creativecommons.org/licenses/by/4.0/', '# Source: '+URL, '# Adaptation: tags only; Russian aliases where available; Q7H Fatiha numbering. No translations.']
    for tag, refs in sorted(grouped.items()):
        if not refs: continue
        title=f'{aliases[tag]} ({tag})' if tag in aliases else tag
        if any(c in title for c in '\t\r\n'): raise ValueError('Invalid alias')
        out.append(f'{SOURCE}\t{title}\t'+' '.join(f'{s}:{a}' for s,a in sorted(refs)))
    result='\n'.join(out)+'\n'
    if len(result.encode('utf-8'))>2*1024*1024 or sum(map(len,grouped.values()))>150000:
        raise ValueError('Result exceeds native index limits')
    return result, len(grouped), len(covered), sum(map(len,grouped.values()))

def main():
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument('--csv',type=pathlib.Path,help='Local QSAC CSV instead of downloading')
    p.add_argument('--output',type=pathlib.Path, default=pathlib.Path(__file__).resolve().parents[1]/'app/src/main/assets/q7h_subject_index/qsac.tsv')
    p.add_argument('--aliases',type=pathlib.Path,help='Optional JSON object: English tag -> Russian alias')
    args=p.parse_args()
    if args.csv:
        raw=args.csv.read_bytes()
    else:
        with urllib.request.urlopen(urllib.request.Request(URL,headers={'User-Agent':'Q7H-index-builder/1.0'}),timeout=60) as r:
            raw=r.read(20*1024*1024+1)
    if len(raw)>20*1024*1024: raise ValueError('Unexpected CSV size')
    aliases=ALIASES.copy()
    if args.aliases:
        import json
        custom=json.loads(args.aliases.read_text(encoding='utf-8'))
        if not isinstance(custom,dict) or any(not isinstance(k,str) or not isinstance(v,str) for k,v in custom.items()): raise ValueError('Aliases must be a string-to-string JSON object')
        aliases.update(custom)
    data,n,v,r=convert(raw.decode('utf-8-sig'),aliases)
    args.output.parent.mkdir(parents=True,exist_ok=True)
    temp=args.output.with_suffix(args.output.suffix+'.tmp')
    temp.write_text(data,encoding='utf-8'); temp.replace(args.output)
    print(f'OK: {n} topics, {v} verses, {r} topic references -> {args.output}')

if __name__=='__main__':
    try: main()
    except Exception as exc:
        print(f'ERROR: {exc}',file=sys.stderr); sys.exit(1)
