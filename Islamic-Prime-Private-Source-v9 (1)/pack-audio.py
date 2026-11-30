from pathlib import Path
import sys, hashlib, os
from cryptography.hazmat.primitives.ciphers.aead import AESGCM
from shutil import copyfile
src,dst=map(Path,sys.argv[1:]); dst.mkdir(parents=True,exist_ok=True)
key=hashlib.sha256(b'Islamic Prime: A Brothers: audio vault v1').digest()
for f in src.rglob('*'):
 if not f.is_file():continue
 rel=f.relative_to(src).as_posix()
 if f.suffix.lower() in ('.mp3','.m4a','.ogg','.wav'):
  output=dst/'vault'/hashlib.sha256(rel.encode()).hexdigest();output.parent.mkdir(exist_ok=True);nonce=os.urandom(12);output.write_bytes(nonce+AESGCM(key).encrypt(nonce,f.read_bytes(),rel.encode()))
 else:
  output=dst/rel;output.parent.mkdir(parents=True,exist_ok=True);copyfile(f,output)
