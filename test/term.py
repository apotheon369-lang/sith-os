import socket,hmac,hashlib,os,struct,json,time,secrets
T=open(os.path.expanduser('~/.config/sith/term-token')).read().strip()
m=lambda t,s:hmac.new(t.encode(),s.encode(),hashlib.sha256).hexdigest()
def conn(tok):
    s=socket.create_connection(('127.0.0.1',7718),5); s.settimeout(6); f=s.makefile('rb')
    n=f.readline().decode().strip(); c=secrets.token_hex(16); s.sendall(f"{c} {m(tok,'c'+n+c)}\n".encode()); r=f.readline().decode().strip()
    return s,f,r==m(T,'s'+c+n)
print('wrong key refused:', not conn('0'*48)[2])
s,f,ok=conn(T); print('right key accepted:',ok)
fr=lambda t,p:struct.pack('>BI',t,len(p))+p
s.sendall(fr(2,json.dumps(dict(command='',cols=61,rows=22)).encode())); time.sleep(1.5)
s.sendall(fr(0,b'stty size; echo $TERM $COLORTERM [$CLAUDECODE]; tty; exit\n')); out=b''; code=None
while code is None:
    h=f.read(5); t,l=struct.unpack('>BI',h); p=f.read(l)
    if t==0: out+=p
    else: code=struct.unpack('>i',p)[0]
print(out.decode()[-260:]); print('exit',code)
