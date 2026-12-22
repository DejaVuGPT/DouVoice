"""Replay VoiceBook's actual queries on synthetic local data. Run from source root."""
import sqlite3, tempfile, re, time, statistics
from pathlib import Path
src=Path('app/src/main/java/app/douvoice/ime/VoiceBook.kt').read_text()
sql=dict(re.findall(r'const val (\w+) = "([^"]+)"',src))
sql.update(re.findall(r'(\w+)\("((?:DELETE|UPDATE)[^"]+)"\)',src))
edit=sql['EDIT']
def init(db):
 db.execute(sql['CREATE'])
 for idx in re.findall(r'execSQL\("(CREATE INDEX [^"]+)"',src): db.execute(idx)
def add(i,keep=0):
 with db:
  db.execute(sql['INSERT'],(i,'语音测评内容'*50+str(i),'原始口述'*50,keep))
  db.execute(sql['TRIM'])
def home():
 return [db.execute(sql['PREVIEW']+end).fetchall() for end in (sql['PLANS']+' LIMIT 5',sql['RECENT'])]
def measurement(label,f,n=200):
 samples=[]
 for i in range(n):
  a=time.perf_counter_ns();f();samples.append((time.perf_counter_ns()-a)/1e6)
 print('%s median %.3f ms, p95 %.3f ms'%(label,statistics.median(samples),sorted(samples)[int(n*.95)]))
with tempfile.TemporaryDirectory() as path:
 name=path+'/test.db'
 db=sqlite3.connect(name);init(db)
 for i in range(110):add(i)
 assert db.execute('select min(id),max(id),count(*) from notes').fetchone()==(11,110,100)
 with db:
  db.execute(edit,('编辑后',11))
  db.execute(sql['KEEP'],(12,))
  for i in range(13,21): db.execute(sql['PLAN'],(i,))
  db.execute(sql['TOGGLE'],(20,))
  db.execute(sql['REMOVE'],(13,))
 for i in range(110,225):add(i)
 a,b=home()
 assert len(a)==5 and a[0][0]==19 and len(b)==100 and b[0][1]==224 and len(b[0][2])==160
 assert db.execute('select count(*) from notes where kept=1').fetchone()[0]==10
 assert db.execute('select body,raw from notes where id=11').fetchone()==('编辑后','原始口述'*50)
 assert db.execute('select plan,kept from notes where id=13').fetchone()==(0,1)
 assert db.execute('select done from notes where id=20').fetchone()==(1,)
 assert len(db.execute('select body from notes where id=?',(b[0][0],)).fetchone()[0])>160
 with db:db.execute(sql['DELETE'],(13,))
 db.close();db=sqlite3.connect(name)
 assert db.execute('select count(*) from notes where id=13').fetchone()==(0,)
 print('PASS SQLite retention, edit, raw, plans, done, removal, deletion, reopen, full text, preview order')
 measurement('100 recent + 9 retained, home queries',home)
 measurement('insert with trim and commit',lambda:add(999))
 with db:
  for i in range(1000):db.execute(sql['INSERT'],(i,'计划'*125,'原始'*100,1))
 measurement('100 recent + 1009 retained, home queries',home)
 print('SQLite synthetic data file, bytes:',Path(name).stat().st_size)
 db.close()

db=sqlite3.connect(':memory:'); init(db)
def start():
 with db:
  cur=db.execute(sql['INSERT'],(1,'口述原文','',0))
  db.execute(sql['TRIM'])
  return cur.lastrowid
def finish(i):
 return db.execute(sql['FINALIZE'],('整理结果',i,'整理结果')).rowcount
def read(i):
 return db.execute("select body,raw from notes where id=?",(i,)).fetchone()
i=start();assert read(i)==('口述原文','')
assert finish(i)==1 and read(i)==('整理结果','口述原文')
assert finish(i)==0
j=start();db.execute(edit,('用户修改',j));assert finish(j)==0 and read(j)==('用户修改','口述原文')
k=start();db.execute(sql['DELETE'],(k,));assert finish(k)==0 and read(k)==None
for n in range(100):add(n)
assert db.execute(edit,('不能假装保存成功',i)).rowcount==0
add(1000,1)
assert len(home()[1])==100 and all(x[3]==0 for x in home()[1])
for x in (j,home()[1][0][0]):db.execute(sql['PLAN'],(x,))
db.execute(sql['TOP'],(j,));assert home()[0][0][0]==j
db.execute(sql['UNKEEP'],(j,));assert home()[0][0][0]==j
print('PASS raw-first, late AI, deleted and expired records, separate retention, plan priority')
db.close()
