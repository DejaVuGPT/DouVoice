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
  db.execute(sql['TRIM'],(100,))
def home():
 return [db.execute(sql['PREVIEW']+end,(100,) if end==sql['RECENT'] else ()).fetchall() for end in (sql['OPEN_PLANS'],sql['RECENT'])]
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
 assert len(a)==3 and a[0][0]==19 and len(b)==100 and b[0][1]==224 and len(b[0][2])==160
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
  db.execute(sql['TRIM'],(100,))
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
assert len(home()[1])==100 and home()[1][0][3]==1 and home()[1][0][1]==1000
for x in (j,home()[1][0][0]):db.execute(sql['PLAN'],(x,))
db.execute(sql['TOP'],(j,));assert home()[0][0][0]==j
db.execute(sql['UNKEEP'],(j,));assert home()[0][0][0]==j
print('PASS raw-first, late AI, deleted and expired records, separate retention, plan priority')
db.close()

# 0.1.64: upgrade v1 in place; the old records, settings and raw text survive.
db=sqlite3.connect(':memory:')
db.execute(sql['CREATE'].replace(',everPinned INTEGER NOT NULL DEFAULT 0',''))
db.execute(sql['INSERT'],(1,'待置顶正文','原话',0))
old=db.execute('select id,body,raw from notes').fetchone()
db.execute('ALTER TABLE notes ADD COLUMN everPinned INTEGER NOT NULL DEFAULT 0')
assert db.execute('select id,body,raw from notes').fetchone()==old
assert db.execute(sql['PIN'],(old[0],)).rowcount==1
assert db.execute(sql['PIN'],(old[0],)).rowcount==1
assert db.execute('select count(*) from notes').fetchone()[0]==1
db.execute(sql['UNKEEP'],(old[0],))
assert db.execute('select kept,everPinned from notes where id=?',(old[0],)).fetchone()==(1,1)
for i in range(150):
 db.execute(sql['INSERT'],(i,'记录','',0))
 db.execute(sql['TRIM'],(100,))
assert db.execute('select body,raw from notes where id=?',(old[0],)).fetchone()==('待置顶正文','原话')
assert len(db.execute(sql['PREVIEW']+sql['RECENT'],(100,)).fetchall())==100
recent=lambda n: db.execute(sql['PREVIEW']+sql['RECENT'],(n,)).fetchall()
assert recent(21)[:10]==recent(10) and len(recent(101))==101
for row in db.execute('select id from notes where kept=0 limit 14').fetchall():db.execute(sql['PLAN'],row)
assert len(db.execute(sql['PREVIEW']+sql['OPEN_PLANS']).fetchall())==3
db.execute(sql['DELETE'],(old[0],))
assert db.execute('select count(*) from notes where id=?',(old[0],)).fetchone()[0]==0
db.close()
print('PASS migration v1 -> v2, idempotent pin, permanent history marker, 3 visible incomplete plans, manual deletion')

# 0.1.67 migration and independent learning corpus: the previous fields and records survive.
db=sqlite3.connect(':memory:')
db.execute(sql['CREATE'].replace(",sourceKind INTEGER NOT NULL DEFAULT 0,modelBody TEXT NOT NULL DEFAULT '',learningVersion INTEGER NOT NULL DEFAULT 1,analyzedVersion INTEGER NOT NULL DEFAULT 0",""))
db.execute(sql['INSERT'],(1,'旧版结果','旧版原稿',1))
db.execute("ALTER TABLE notes ADD COLUMN sourceKind INTEGER NOT NULL DEFAULT 0")
db.execute("ALTER TABLE notes ADD COLUMN modelBody TEXT NOT NULL DEFAULT ''")
db.execute(sql['CREATE_LEARNING'])
assert db.execute('select id,body,raw,kept,sourceKind,modelBody from notes').fetchone()==(1,'旧版结果','旧版原稿',1,0,'')
db.execute("update notes set sourceKind=2,modelBody='已润色结果' where id=1")
db.execute("insert into learn_edits values(1,2,'已润色结果','人工修改','旧版原稿',1)")
assert db.execute('select count(*) from learn_edits').fetchone()[0]==1
db.execute(sql['DELETE'],(1,))
db.execute(sql['PRUNE_LEARNING'])
assert db.execute('select count(*) from learn_edits').fetchone()[0]==0
for i in range(150):
 cur=db.execute(sql['INSERT'],(i,'测试','',1))
 db.execute("insert into learn_edits values(?,?,?,?,?,?)",(cur.lastrowid,i,'误听','正确','',0))
db.execute(sql['PRUNE_LEARNING'])
assert db.execute('select count(*) from learn_edits').fetchone()[0]==120
db.execute('delete from learn_edits')
assert db.execute('select count(*) from notes').fetchone()[0]==150
print('PASS v2->v3 non-destructive migration, separate bounded correction corpus, delete/clear without loss of notes')
db.close()

# 0.1.68: revision-based incremental learning; old data remains, a new edit is eligible again.
db=sqlite3.connect(':memory:')
db.execute(sql['CREATE'].replace(",learningVersion INTEGER NOT NULL DEFAULT 1,analyzedVersion INTEGER NOT NULL DEFAULT 0",""))
db.execute(sql['CREATE_LEARNING'])
for i in range(45):
 db.execute(sql['INSERT'],(i,'示例短语'+str(i),'',0))
db.execute("ALTER TABLE notes ADD COLUMN learningVersion INTEGER NOT NULL DEFAULT 1")
db.execute("ALTER TABLE notes ADD COLUMN analyzedVersion INTEGER NOT NULL DEFAULT 0")
assert len(db.execute(sql['PENDING_TERMS']).fetchall())==45
for row in db.execute(sql['PENDING_TERMS']).fetchall()[:20]:
 db.execute(sql['MARK_ANALYZED'],(row[3],row[0],row[3]))
assert len(db.execute(sql['PENDING_TERMS']).fetchall())==25
assert db.execute(sql['COUNT_ANALYZED']).fetchone()[0]==20
row=db.execute("select id,learningVersion from notes where analyzedVersion>0 limit 1").fetchone()
db.execute("UPDATE notes SET learningVersion=learningVersion+1,body='人工新修改' where id=?",(row[0],))
db.execute(sql['MARK_ANALYZED'],(row[1],row[0],row[1]))
assert db.execute('select analyzedVersion<learningVersion from notes where id=?',(row[0],)).fetchone()[0]==1
assert len(db.execute(sql['PENDING_TERMS']).fetchall())==26
db.execute('INSERT INTO learn_edits VALUES(?,?,?,?,?,?)',(row[0],1,'示例','人工新修改','',1))
assert len(db.execute(sql['PENDING_EDITS']).fetchall())==1
assert len(db.execute(sql['PENDING_TERMS']).fetchall())==25
db.execute('delete from learn_edits')
db.execute('update notes set analyzedVersion=0')
assert len(db.execute(sql['PENDING_TERMS']).fetchall())==45
assert db.execute('select count(*) from notes').fetchone()[0]==45
print('PASS v3->v4 revision migration, incremental 20-item batches, new correction, stale response and clear preserve history')
for cap in (100,500,1000):
 db=sqlite3.connect(':memory:');init(db)
 db.executemany(sql['INSERT'],((i,"记录","",int(i==0)) for i in range(1010)))
 db.execute(sql['TRIM'],(cap,))
 assert db.execute("select count(*),sum(kept) from notes").fetchone()==(cap+1,1)
 db.close()
print('PASS 100/500/1000 ordinary + kept')

# AI drafts and hand-written memos cannot become retrospective speech evidence.
db=sqlite3.connect(':memory:');init(db)
db.execute(sql["CREATE_LEARNING"])
for kind in range(5):
 db.execute("INSERT INTO notes(stamp,body,raw,sourceKind) VALUES(?,?,?,?)",(500,'润色结果','原始口述',kind))
assert [x[2] for x in db.execute(sql['MEMORY'],(100,))]==['原始口述']*2
assert not db.execute(sql['MEMORY'],(501,)).fetchall()
assert all(x[1]=='原始口述' for x in db.execute(sql['PENDING_TERMS']))
print('PASS raw-only learning and memory source isolation')
db.close()
