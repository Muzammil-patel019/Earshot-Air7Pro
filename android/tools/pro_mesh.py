"""Rebuild Air 7 Pro display meshes from the MIT-licensed Earshot mesh parts.
Run with Python 3 and NumPy. Coordinates are approximate millimetres.
"""
from pathlib import Path
import subprocess, sys
import struct
import numpy as np

WEB = Path(__file__).resolve().parents[1]/'app/src/main/assets/web'

def parts(file):
    # Passing a pristine upstream web folder is useful for source archive builds.
    buf = ((Path(sys.argv[1])/file).read_bytes() if len(sys.argv)>1 else
           subprocess.check_output(["git","show","e212018de46be034b85af2302de45274d892320d:android/app/src/main/assets/web/"+file]))
    offset = 0
    while offset < len(buf):
        n,m = struct.unpack_from('<II',buf,offset)
        offset += 8
        vertices = np.frombuffer(buf,'<i2',8*n,offset).reshape(-1,8).copy()
        offset += 16*n
        indices = np.frombuffer(buf,'<u2',m,offset).reshape(-1,3).copy()
        offset += (m*2+3)//4*4
        yield vertices,indices

def pack(v,t):
    assert len(v)<65536 and 0<=t.min() and t.max()<len(v)
    data = struct.pack('<II',len(v),t.size)+v.astype('<i2').tobytes()+t.astype('<u2').tobytes()
    return data+b'\0'*(-len(data)%4)

def transform(v, xyz, normals):
    assert abs(xyz).max()<32.767
    v[:,:3] = np.rint(1000*xyz)
    v[:,4:7] = np.rint(32767*normals / np.maximum(np.linalg.norm(normals,axis=1,keepdims=True),1e-6))

v,t = next(parts('buds.bin'))
mat = (v[:,3] >> 8) & 255
# Remove the Air 7's slotted front. Retain the acoustic housing, microphones,
# silicone tip and metal contacts. Reshape the stem below the speaker.
# Close the rim behind the new paddle by retaining the underlying support.
support=np.isin(mat,[1,3])
v[support,3] = 511
v[support,1] = np.rint(-2890+.038*(v[support,0]/1000)**2*1000)
v[support,4] = (v[support,0]*2.35).astype(int)
v[support,5] = -31500
v[support,6] = 0
ids,idx=np.unique(t,return_inverse=True)
t=idx.reshape(-1,3)
v=v[ids]
xyz=v[:,:3]/1000
n=v[:,4:7]/32767
x,y,z=xyz.T
stem = np.clip((4-y)/5,0,1)
width = 1 + .045*stem
x *= width
n[:,0] /= width
z += .085*np.minimum(z,0)
n[:,2] /= np.where(z < 0,1.085,1)
transform(v,xyz,n)

# Loft a continuous curved aluminium paddle with a crowned face and rounded ends.
rows,cols=86,42
face=[]
tri=[]
for i in range(rows+1):
    a=np.pi*(i/rows-.5)
    z=13.49*np.sin(a)
    dz=max(0,abs(z)-9.65)
    radius=np.sqrt(max(0,3.85**2-dz**2))
    for j in range(cols+1):
        x=radius*np.sin(np.pi*(j/cols-.5))
        # Reflective bevel follows the whole stadium including the end caps.
        distance=np.hypot(x,dz)
        bevel=max(0.,distance-3.43)
        y=-3.19+.038*x*x+bevel*bevel*1.32
        slope=2.64*bevel/max(distance,1e-6)
        normal=np.array([(.076+slope)*x/1.04,-1,slope*dz*np.sign(z)])
        normal/=np.linalg.norm(normal)
        face.append([round(1040*x),round(1000*y),round(1000*(z+.085*min(0,z))),511,
                     *np.rint(normal*32767).astype(int),0])
        if i and j:
            k=len(v)+len(face)-1
            tri.extend([[k-cols-2,k-cols-1,k],[k-cols-2,k,k-1]])
(WEB/'buds.bin').write_bytes(pack(np.vstack((v,face)),np.vstack((t,tri))))

# Deeper rounded metal cover and a wider lamp; retain the hinge/charging cradle.
case=b''
for index,(v,t) in enumerate(parts('case.bin')):
    xyz=v[:,:3]/1000
    n=v[:,4:7]/32767
    x,y,z=xyz.T
    # Slightly deeper case and rolled shoulders. Leave the hinge on its axis.
    y*=1.025
    n[:,1]/=1.025
    if index==1:
        z*=1.15
        n[:,2]/=1.15
    if index==0:
        led=(v[:,3]>>8)==8
        x[led]*=1.25
        z[led]=-4.3+(z[led]+4.3)*1.06
    transform(v,xyz,n)
    case+=pack(v,t)
(WEB/'case.bin').write_bytes(case)
