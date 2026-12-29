"""An MP4 written in pieces is made to say of itself 120 frames a second (the length of a frame that stands in its head, which its
pieces override): what a phone's reader tells of such a film. For the emulator's check of the film's facts; says120.py film.mp4"""
import struct, sys
p = sys.argv[1]
b = bytearray(open(p, 'rb').read())
at = b.find(b'mdhd')
scale = struct.unpack('>I', b[at + 16:at + 20])[0] if b[at + 4] == 0 else struct.unpack('>I', b[at + 24:at + 28])[0]
t = b.find(b'trex')
assert t > 0, 'no pieces in it'
was = struct.unpack('>I', b[t + 16:t + 20])[0]
b[t + 16:t + 20] = struct.pack('>I', scale // 120)
open(p, 'wb').write(b)
print(f'a second is {scale}; a frame in its head {was}, now {scale // 120}')
