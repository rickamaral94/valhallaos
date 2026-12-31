"""O controle embutido manda dados a cada 6 ms, não a cada 12 (vendor_dlkm).

O driver moorechip-joystick pede ao controle, sempre que ele liga, uma "taxa de
quadros" 7. Com 1, medido num Portal em 30/12/2026: 92 -> 202 envios por segundo
com o controle parado e 11,8 -> 5,9 ms em média girando os analógicos, sem dado
corrompido nem aperto falso em 99 apertos. Muda só esse número, nos dois pontos
em que o driver o envia; a imagem mantém o tamanho e todo o resto.
"""
import struct

MODULE = "/lib/modules/moorechip-joystick.ko"
VENDOR, RATE = 7, 1


class Refused(Exception):
    pass


def movk(rate):  # movk x9, #rate, lsl #48: big-endian, the upper half of {debounce, frame_rate}
    return struct.pack("<I", 0xF2E00000 | (rate << 8) << 5 | 9)


def patch(image: bytes, module: bytes) -> bytes:
    """The same vendor_dlkm image with the faster rate; refuses a driver it does not know."""
    if module[:4] != b"\x7fELF" or b"moorechip_joystick" not in module:
        raise Refused("driver do controle não encontrado")
    if module.count(movk(VENDOR)) != 2:
        raise Refused("driver do controle diferente do esperado")
    if image.count(module) != 1:
        raise Refused("driver do controle fragmentado ou repetido na imagem")
    at = image.index(module)
    return image[:at] + module.replace(movk(VENDOR), movk(RATE)) + image[at + len(module):]
