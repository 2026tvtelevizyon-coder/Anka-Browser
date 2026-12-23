#!/usr/bin/env python3
"""
class2smali — JVM class dosyalarını smali'ye çevirir.

Kullanım:  python3 class2smali.py <classes-dir> <smali-out-dir>

Kısıtlar (hatayla durur):
  * invokedynamic yok (lambda / SAM dönüşümü kullanmayın)
  * multianewarray, jsr/ret yok
  * Kotlin: named / anonymous inner class kullanın
"""
import os, struct, sys

class ConvError(Exception):
    pass

def u2(b, o): return struct.unpack_from(">H", b, o)[0]
def u4(b, o): return struct.unpack_from(">I", b, o)[0]
def i2(b, o):
    v = u2(b, o); return v - 65536 if v >= 32768 else v
def i4(b, o): return struct.unpack_from(">i", b, o)[0]
def i1(b, o):
    v = b[o]; return v - 256 if v >= 128 else v

class CP:
    def __init__(self, data, off):
        self.entries = [None]
        count = u2(data, off); off += 2
        i = 1
        while i < count:
            tag = data[off]; off += 1
            if tag == 1:
                ln = u2(data, off); off += 2
                self.entries.append(("Utf8", data[off:off+ln])); off += ln
            elif tag in (3, 4):
                self.entries.append((tag, i4(data, off))); off += 4
            elif tag in (5, 6):
                self.entries.append((tag, struct.unpack_from(">q" if tag == 5 else ">d", data, off)[0])); off += 8
                self.entries.append(None)  # çift-slot: sonraki indeks kullanılmaz
                i += 1
            elif tag in (7, 8, 16, 19, 20):
                self.entries.append((tag, u2(data, off))); off += 2
            elif tag in (9, 10, 11, 12, 17, 18):
                self.entries.append((tag, (u2(data, off), u2(data, off + 2)))); off += 4
            elif tag == 15:
                self.entries.append((tag, (data[off], u2(data, off + 1)))); off += 3
            else:
                raise ConvError(f"bilinmeyen CP etiketi {tag}")
            i += 1
        self.end = off
    def utf8(self, idx):
        raw = self.entries[idx][1]
        s = raw.decode("utf-8", "surrogatepass")
        return s.replace("\udc80", "\0")
    def name(self, idx): return self.utf8(self.entries[idx][1])
    def class_smali(self, idx): return "L" + self.utf8(self.entries[idx][1]) + ";" 
    def ref_class_name(self, idx):
        return "L" + self.utf8(self.entries[self.entries[idx][1][0]][1]) + ";" 
    def ref_name_type(self, idx):
        # Fieldref / Methodref / InterfaceMethodref: (class_idx, name_and_type_idx)
        nat = self.entries[self.entries[idx][1][1]][1]
        return self.utf8(nat[0]), self.utf8(nat[1])
    def indy_name_type(self, idx):
        # InvokeDynamic: (bootstrap_method_attr_index, name_and_type_idx)
        nat = self.entries[self.entries[idx][1][1]][1]
        return self.utf8(nat[0]), self.utf8(nat[1])

def parse_type(desc, pos):
    if desc[pos] == "L":
        end = desc.index(";", pos)
        return desc[pos:end+1], 1, "R"
    if desc[pos] == "[":
        nxt, _, _ = parse_type(desc, pos + 1)
        return "[" + nxt, 1, "R"
    return {"B": ("I", 1, "I"), "C": ("I", 1, "I"), "F": ("F", 1, "F"), "I": ("I", 1, "I"),
            "J": ("J", 2, "J"), "S": ("I", 1, "I"), "Z": ("I", 1, "I"), "D": ("D", 2, "D"),
            "V": ("V", 0, "V")}[desc[pos]]

def parse_params(desc):
    types, kinds, slots = [], [], 0
    pos = 1
    while desc[pos] != ")":
        t, s, k = parse_type(desc, pos)
        types.append(t); kinds.append(k); slots += s; pos += len(t)
    ret, _, rk = parse_type(desc, pos + 1)
    return types, kinds, slots, ret, rk

def double_high16(x):
    import struct
    bits = struct.unpack(">Q", struct.pack(">d", x))[0]
    # smali 2.0.2: const-wide/high16 tam 64-bit değer + 'L' soneki ister
    return hex(bits) + "L" 

def smali_str(s):
    out = ['"']
    for ch in s:
        o = ord(ch)
        if ch == '"': out.append('\\"')
        elif ch == '\\': out.append('\\\\')
        elif ch == '\n': out.append('\\n')
        elif ch == '\r': out.append('\\r')
        elif ch == '\t': out.append('\\t')
        elif o < 0x20 or o > 0x7E: out.append('\\u%04x' % o)
        else: out.append(ch)
    out.append('"')
    return "".join(out)

def flags_str(flags):
    parts = []
    if flags & 0x0001: parts.append("public")
    if flags & 0x0002: parts.append("private")
    if flags & 0x0004: parts.append("protected")
    if flags & 0x0008: parts.append("static")
    if flags & 0x0010: parts.append("final")
    if flags & 0x0100: parts.append("native")
    if flags & 0x0400: parts.append("abstract")
    if flags & 0x0200: parts.append("volatile")
    if flags & 0x0040 and False: parts.append("transient")
    return " ".join(parts)

# Talimat uzunlukları (byte). -1: özel (switch/wide)
LEN = {}
for op in range(256): LEN[op] = 1
for op in (0x10, 0x12, 0x15, 0x16, 0x17, 0x18, 0x19, 0x36, 0x37, 0x38, 0x39, 0x3A, 0xBC): LEN[op] = 2
for op in (0x11, 0x13, 0x14, 0x84, 0x99, 0x9A, 0x9B, 0x9C, 0x9D, 0x9E, 0x9F, 0xA0, 0xA1, 0xA2,
           0xA3, 0xA4, 0xA5, 0xA6, 0xA7, 0xB2, 0xB3, 0xB4, 0xB5, 0xB6, 0xB7, 0xB8, 0xBA,
           0xBB, 0xBD, 0xBF, 0xC0, 0xC1, 0xC5, 0xC6, 0xC7): LEN[op] = 3
LEN[0xB9] = 4  # invokeinterface: index(2) + zero(1) + nargs(1)
LEN[0xBA] = 5  # invokedynamic: index(2) + zero(2) + bsm args(1)
LEN[0xAA] = -1; LEN[0xAB] = -1; LEN[0xC4] = -1; LEN[0xC8] = 5; LEN[0xC9] = 5

def instr_len(code, pc):
    op = code[pc]
    if op == 0xAA:
        p = pc + 4 - ((pc + 4) % 4)
        return (p - pc) + 12 + 4 * (i4(code, p + 8) - i4(code, p + 4) + 1)
    if op == 0xAB:
        p = pc + 4 - ((pc + 4) % 4)
        return (p - pc) + 8 + 8 * i4(code, p + 4)
    if op == 0xC4:
        return 6 if code[pc + 1] in (0x84, 0xC5) else 4
    return LEN[op]

def switch_pad(code, pc):
    return pc + 4 - ((pc + 4) % 4)

def read_class(path):
    data = open(path, "rb").read()
    if data[:4] != b"\xca\xfe\xba\xbe": raise ConvError(f"{path}: class dosyası değil")
    off = 8
    cp = CP(data, off); off = cp.end
    access = u2(data, off); this_idx = u2(data, off + 2); super_idx = u2(data, off + 4); off += 6
    icount = u2(data, off); off += 2
    ifaces = [cp.name(u2(data, off + 2 * i)) for i in range(icount)]; off += 2 * icount
    fcount = u2(data, off); off += 2
    fields = []
    for _ in range(fcount):
        fa, ni, di = u2(data, off), u2(data, off + 2), u2(data, off + 4); off += 6
        acount = u2(data, off); off += 2
        for _ in range(acount): off += 6 + u4(data, off + 2)
        fields.append((fa, cp.utf8(ni), cp.utf8(di)))
    mcount = u2(data, off); off += 2
    methods = []
    bsm_list = []
    for _ in range(mcount):
        ma, ni, di = u2(data, off), u2(data, off + 2), u2(data, off + 4); off += 6
        acount = u2(data, off); off += 2
        code = None
        for _ in range(acount):
            aname = cp.utf8(u2(data, off)); alen = u4(data, off + 2); body = off + 6
            if aname == "Code":
                max_stack = u2(data, body); max_locals = u2(data, body + 2)
                clen = u4(data, body + 4); code_bytes = data[body + 8:body + 8 + clen]
                p = body + 8 + clen
                exc_count = u2(data, p); p += 2
                excs = []
                for _e in range(exc_count):
                    excs.append((u2(data, p), u2(data, p + 2), u2(data, p + 4), u2(data, p + 6))); p += 8
                code = (max_stack, max_locals, code_bytes, excs)
            off = body + alen
        methods.append((ma, cp.utf8(ni), cp.utf8(di), code))
    # class-level attribute'lar: metot bloğunun sonundan itibaren
    acount = u2(data, off); off += 2
    for _ in range(acount):
        aname = cp.utf8(u2(data, off)); alen = u4(data, off + 2); body = off + 6
        if aname == "BootstrapMethods":
            n = u2(data, body); body += 2
            for _k in range(n):
                bsm_idx = u2(data, body); nargs = u2(data, body + 2); body += 4
                args = [u2(data, body + 2 * j) for j in range(nargs)]; body += 2 * nargs
                bsm_list.append((bsm_idx, args))
        off = body + alen
    return {"access": access, "this": cp.name(this_idx), "super": cp.name(super_idx) if super_idx else None,
            "ifaces": ifaces, "fields": fields, "methods": methods, "cp": cp, "bsm": bsm_list}

def slots_of(kind): return 2 if kind in ("J", "D") else 1

# Stack etkisi: (pops, push) — pops: kind listesi (stackten çekme sırasıyla, en üst önce değil)
def effect(op, code, pc, cls):
    """(pop_kinds, push_kind|None, terminator, successors)"""
    cp = cls["cp"]
    if op == 0x00: return [], None, False, None  # nop
    if op in (0x02, 0x03, 0x04, 0x05, 0x06, 0x07, 0x08, 0x09, 0x0A, 0x0B, 0x0C, 0x0D, 0x0E, 0x0F, 0x10, 0x11, 0x12, 0x13, 0x14):
        return [], {"0x02": "I", "0x03": "I", "0x04": "I", "0x05": "I", "0x06": "I", "0x07": "I", "0x08": "I",
                    "0x09": "J", "0x0A": "J", "0x0B": "F", "0x0C": "F", "0x0D": "F", "0x0E": "D", "0x0F": "D"}.get(hex(op), "R"), False, None
    if op in (0x15, 0x16, 0x17, 0x18, 0x19, 0x1A, 0x1B, 0x1C, 0x1D, 0x1E, 0x1F, 0x20, 0x21, 0x22, 0x23, 0x24, 0x25, 0x26, 0x27, 0x28, 0x29, 0x2A, 0x2B, 0x2C, 0x2D):
        k = {0x15: "I", 0x16: "J", 0x17: "F", 0x18: "D", 0x19: "R", 0x1A: "I", 0x1B: "I", 0x1C: "I", 0x1D: "I",
             0x1E: "J", 0x1F: "J", 0x20: "J", 0x21: "J", 0x22: "F", 0x23: "F", 0x24: "F", 0x25: "F",
             0x26: "D", 0x27: "D", 0x28: "D", 0x29: "D", 0x2A: "R", 0x2B: "R", 0x2C: "R", 0x2D: "R"}[op]
        return [], k, False, None
    if op in (0x36, 0x37, 0x38, 0x39, 0x3A, 0x3B, 0x3C, 0x3D, 0x3E, 0x3F, 0x40, 0x41, 0x42, 0x43, 0x44, 0x45, 0x46,
              0x47, 0x48, 0x49, 0x4A, 0x4B, 0x4C, 0x4D, 0x4E):
        k = {0x36: "I", 0x37: "J", 0x38: "F", 0x39: "D", 0x3A: "R", 0x3B: "I", 0x3C: "I", 0x3D: "I", 0x3E: "I",
             0x3F: "J", 0x40: "J", 0x41: "J", 0x42: "J", 0x43: "F", 0x44: "F", 0x45: "F", 0x46: "F",
             0x47: "D", 0x48: "D", 0x49: "D", 0x4A: "D", 0x4B: "R", 0x4C: "R", 0x4D: "R", 0x4E: "R"}[op]
        return [k], None, False, None
    if op in (0x2E, 0x2F, 0x30, 0x31, 0x32, 0x33, 0x34, 0x35):
        k = {0x2E: "I", 0x2F: "J", 0x30: "F", 0x31: "D", 0x32: "R", 0x33: "I", 0x34: "I", 0x35: "I"}[op]
        return ["R", "I"], k, False, None
    if op in (0x4F, 0x50, 0x51, 0x52, 0x53, 0x54, 0x55, 0x56):
        k = {0x4F: "I", 0x50: "J", 0x51: "F", 0x52: "D", 0x53: "R", 0x54: "I", 0x55: "I", 0x56: "I"}[op]
        return ["R", "I", k], None, False, None
    if op == 0x57: return ["I"], None, False, None
    if op == 0x58: return ["I", "I"], None, False, None
    if op == 0x59: return [], None, False, None  # dup: stack analizi için özel
    if op in (0x5A, 0x5B, 0x5D, 0x5E): return [], None, False, None
    if op == 0x5C: return [], None, False, None
    if op == 0x5F: return [], None, False, None
    if op in (0x60, 0x64, 0x68, 0x6C, 0x70, 0x78, 0x7C, 0x7E, 0x80, 0x82): return ["I", "I"], "I", False, None
    if op in (0x61, 0x65, 0x69, 0x6D, 0x71, 0x79, 0x7D, 0x7F, 0x81, 0x83): return ["J", "J"], "J", False, None
    if op in (0x62, 0x66, 0x6A, 0x6E, 0x72): return ["F", "F"], "F", False, None
    if op in (0x63, 0x67, 0x6B, 0x6F, 0x73): return ["D", "D"], "D", False, None
    if op in (0x74, 0x75, 0x76, 0x77): return [{0x74: "I", 0x75: "J", 0x76: "F", 0x77: "D"}[op]], {0x74: "I", 0x75: "J", 0x76: "F", 0x77: "D"}[op], False, None
    if op == 0x84: return [], None, False, None
    if op in (0x85, 0x86, 0x87, 0x88, 0x89, 0x8A, 0x8B, 0x8C, 0x8D, 0x8E, 0x8F, 0x90, 0x91, 0x92, 0x93):
        src, dst = {0x85: ("I", "J"), 0x86: ("I", "F"), 0x87: ("I", "D"), 0x88: ("J", "I"), 0x89: ("J", "F"),
                    0x8A: ("J", "D"), 0x8B: ("F", "I"), 0x8C: ("F", "J"), 0x8D: ("F", "D"), 0x8E: ("D", "I"),
                    0x8F: ("D", "J"), 0x90: ("D", "F"), 0x91: ("I", "I"), 0x92: ("I", "I"), 0x93: ("I", "I")}[op]
        return [src], dst, False, None
    if op == 0x94: return ["J", "J"], "I", False, None
    if op in (0x95, 0x96): return ["F", "F"], "I", False, None
    if op in (0x97, 0x98): return ["D", "D"], "I", False, None
    if op in (0x99, 0x9A, 0x9B, 0x9C, 0x9D, 0x9E): return ["I"], None, True, [pc + i2(code, pc + 1)]
    if op in (0x9F, 0xA0, 0xA1, 0xA2, 0xA3, 0xA4): return ["I", "I"], None, True, [pc + i2(code, pc + 1)]
    if op in (0xA5, 0xA6): return ["R", "R"], None, True, [pc + i2(code, pc + 1)]
    if op == 0xA7: return [], None, True, [pc + i2(code, pc + 1)]
    if op in (0xAA, 0xAB):
        tgts = []
        if op == 0xAA:
            p = switch_pad(code, pc)
            tgts.append(pc + i4(code, p))
            low, high = i4(code, p + 4), i4(code, p + 8)
            for k in range(high - low + 1): tgts.append(pc + i4(code, p + 12 + 4 * k))
        else:
            p = switch_pad(code, pc)
            tgts.append(pc + i4(code, p))
            for k in range(i4(code, p + 4)): tgts.append(pc + i4(code, p + 8 + 8 * k + 4))
        return ["I"], None, True, tgts
    if op in (0xAC, 0xB0): return ["I" if op == 0xAC else "R"], None, True, []
    if op in (0xAD, 0xAF): return ["J" if op == 0xAD else "D"], None, True, []
    if op == 0xAE: return ["F"], None, True, []
    if op == 0xB1: return [], None, True, []
    if op == 0xB2:
        return [], parse_type(cp.ref_name_type(u2(code, pc + 1))[1], 0)[2], False, None
    if op == 0xB3: return [parse_type(cp.ref_name_type(u2(code, pc + 1))[1], 0)[2]], None, False, None
    if op == 0xB4: return ["R"], parse_type(cp.ref_name_type(u2(code, pc + 1))[1], 0)[2], False, None
    if op == 0xB5:
        return ["R", parse_type(cp.ref_name_type(u2(code, pc + 1))[1], 0)[2]], None, False, None
    if op in (0xB6, 0xB7, 0xB8, 0xB9):
        _t, md = cp.ref_name_type(u2(code, pc + 1))
        rk = parse_params(md)[4]
        pops = (["R"] + parse_params(md)[1]) if op != 0xB8 else parse_params(md)[1]
        return pops, (None if rk == "V" else rk), False, None
    if op == 0xBA:
        _t, md = cp.indy_name_type(u2(code, pc + 1))
        return parse_params(md)[1], parse_params(md)[4], False, None
    if op == 0xBB: return [], "R", False, None
    if op in (0xBC, 0xBD): return ["I"], "R", False, None
    if op == 0xBE: return ["R"], "I", False, None
    if op == 0xBF: return ["R"], None, True, []
    if op in (0xC0, 0xC1): return ["R"], "I" if op == 0xC1 else "R", False, None
    if op in (0xC2, 0xC3): return ["R"], None, False, None
    if op in (0xC6, 0xC7): return ["R"], None, True, [pc + i2(code, pc + 1)]
    if op == 0xC8: return [], None, True, [pc + 4 + i4(code, pc + 2)]
    if op == 0xC4:
        n = code[pc + 1]
        if n in (0x15, 0x16, 0x17, 0x18, 0x19): return [], {0x15: "I", 0x16: "J", 0x17: "F", 0x18: "D", 0x19: "R"}[n], False, None
        if n in (0x36, 0x37, 0x38, 0x39, 0x3A): return [{0x36: "I", 0x37: "J", 0x38: "F", 0x39: "D", 0x3A: "R"}[n]], None, False, None
        return [], None, False, None
    raise ConvError(f"desteklenmeyen opcode {hex(op)} pc={pc}")

class Translator:
    def __init__(self, cls, mflags, mname, mdesc, code):
        self.cls = cls; self.flags = mflags; self.name = mname; self.desc = mdesc
        self.max_stack, self.max_locals, self.code, self.excs = code
        self.params, self.param_kinds, self.param_slots, self.ret, self.ret_kind = parse_params(mdesc)
        self.is_static = bool(mflags & 0x0008)
        if not self.is_static:
            self.param_slots += 1  # 'this' p0
        self._local_pool_n = max(15 - self.max_stack, 1)
        self.vbase = 15 - self.max_stack  # stack penceresi (+1 dup payı): v(15-max_stack)..v15
        self.registers = 16
        self._lambda_classes = []
        self._lambda_cache = {}
        self._lambda_counter = 0

    def local_reg(self, idx):
        if idx < self.param_slots: return f"p{idx}"
        return self._local_map[idx]  # liveness tahsisinden sonra doldurulur

    def canon(self, byte_slot): return f"v{self.vbase + byte_slot}"

    def _compute_starts(self):
        code = self.code
        starts = {0}
        pc = 0
        while pc < len(code):
            op = code[pc]
            _p, _push, term, succs = effect(op, code, pc, self.cls)
            if succs: starts.update(succs)
            nxt = pc + instr_len(code, pc)
            if nxt < len(code) and op in (0x99, 0x9A, 0x9B, 0x9C, 0x9D, 0x9E, 0x9F,
                    0xA0, 0xA1, 0xA2, 0xA3, 0xA4, 0xA5, 0xA6, 0xAA, 0xAB, 0xC6, 0xC7):
                starts.add(nxt)
            pc = nxt
        for (s, e, h, _t) in self.excs: starts.update([s, e, h])
        return sorted(x for x in starts if 0 <= x < len(code))

    def analyze(self):
        code = self.code
        starts = self._compute_starts()

        def depth_slots(st):
            return sum(slots_of(k) for _r, k in st)

        entry = {starts[0]: []}
        for (_s, _e, h, _t) in self.excs: entry[h] = [(self.canon(0), "R")]
        changed = True
        while changed:
            changed = False
            for start in starts:
                if start not in entry: continue
                stack = list(entry[start])
                pc = start
                while pc < len(code):
                    op = code[pc]
                    pops, push, term, succs = effect(op, code, pc, self.cls)
                    if op in (0x15, 0x16, 0x17, 0x18, 0x19):
                        k = {0x15: "I", 0x16: "J", 0x17: "F", 0x18: "D", 0x19: "R"}[op]
                        stack.append((self.local_reg(code[pc + 1]), k))
                    elif 0x1A <= op <= 0x2D:
                        grp = [(0x1A, "I"), (0x1E, "J"), (0x22, "F"), (0x26, "D"), (0x2A, "R")]
                        base, k = next((b, v) for b, v in grp if b <= op < b + 4)
                        stack.append((self.local_reg(op - base), k))
                    elif op == 0xC4 and code[pc + 1] in (0x15, 0x16, 0x17, 0x18, 0x19):
                        n = code[pc + 1]
                        k = {0x15: "I", 0x16: "J", 0x17: "F", 0x18: "D", 0x19: "R"}[n]
                        stack.append((self.local_reg(u2(code, pc + 2)), k))
                    elif op == 0x59:
                        if stack: stack.append(stack[-1])
                    elif op == 0x5A:
                        if len(stack) >= 2: stack.append(stack[-1])
                    elif op == 0x5B:
                        if len(stack) >= 2:
                            a = stack.pop(); b = stack.pop()
                            stack.append(a); stack.append(b); stack.append(a)
                    elif op == 0x5C:
                        if stack and stack[-1][1] in ("J", "D"): stack.append(stack[-1])
                        elif len(stack) >= 2:
                            a = stack.pop(); b = stack.pop()
                            stack.append(a); stack.append(b)
                    elif op == 0x5D:
                        if stack and stack[-1][1] in ("J", "D"): stack.append(stack[-1])
                        elif len(stack) >= 2:
                            a = stack.pop(); b = stack.pop()
                            stack.append(a); stack.append(b)
                    elif op == 0x5E:
                        if stack and stack[-1][1] in ("J", "D"): stack.append(stack[-1])
                        elif len(stack) >= 2:
                            a = stack.pop(); b = stack.pop()
                            stack.append(b); stack.append(a); stack.append(b)
                    elif op == 0x5F:
                        if len(stack) >= 2: stack[-2], stack[-1] = stack[-1], stack[-2]
                    elif op in (0x60, 0x61, 0x62, 0x63, 0x64, 0x65, 0x66, 0x67, 0x68, 0x69, 0x6A, 0x6B,
                                0x6C, 0x6D, 0x6E, 0x6F, 0x70, 0x71, 0x72, 0x73, 0x78, 0x79, 0x7A, 0x7B, 0x7C,
                                0x7D, 0x7E, 0x7F, 0x80, 0x81, 0x82, 0x83):
                        if len(stack) >= 2:
                            a = stack[-2]; stack[-2:] = [a]
                    elif op in (0x74, 0x75, 0x76, 0x77, 0x85, 0x86, 0x87, 0x88, 0x89, 0x8A, 0x8B, 0x8C,
                                0x8D, 0x8E, 0x8F, 0x90, 0x91, 0x92, 0x93, 0x94, 0x95, 0x96, 0x97, 0x98):
                        pass  # tek operand: register aynen kalır
                    else:
                        for _ in pops:
                            if stack: stack.pop()
                        if push: stack.append((self.canon(depth_slots(stack)), push))
                    if term:
                        for t in (succs or []):
                            if t in starts and t not in entry:
                                entry[t] = list(stack); changed = True
                        if op in (0x99, 0x9A, 0x9B, 0x9C, 0x9D, 0x9E, 0x9F, 0xA0, 0xA1, 0xA2,
                                  0xA3, 0xA4, 0xA5, 0xA6, 0xAA, 0xAB, 0xC6, 0xC7):
                            nxt2 = pc + instr_len(code, pc)
                            if nxt2 in starts and nxt2 not in entry:
                                entry[nxt2] = list(stack); changed = True
                        break
                    nxt = pc + instr_len(code, pc)
                    if nxt in starts:
                        if nxt not in entry:
                            entry[nxt] = list(stack); changed = True
                        break
                    pc = nxt
        for s in starts:
            entry.setdefault(s, [])
        self._starts = starts
        self._entry = entry
        return entry

    def _local_access(self, op, pc):
        """(uses, defs) - JVM yerel indeksleri"""
        code = self.code
        if op in (0x15, 0x16, 0x17, 0x18, 0x19): return {code[pc + 1]}, set()
        if 0x1A <= op <= 0x2D:
            return {op - 0x1A + 0 if op < 0x1E else (op - 0x1E + 0 if op < 0x22 else (op - 0x22 if op < 0x26 else (op - 0x26 if op < 0x2A else op - 0x2A)))}, set()
        if op == 0xC4 and code[pc + 1] in (0x15, 0x16, 0x17, 0x18, 0x19): return {u2(code, pc + 2)}, set()
        if op == 0xC4 and code[pc + 1] in (0x36, 0x37, 0x38, 0x39, 0x3A): return set(), {u2(code, pc + 2)}
        if op in (0x36, 0x37, 0x38, 0x39, 0x3A): return set(), {code[pc + 1]}
        if 0x3B <= op <= 0x4E: return set(), {op - 0x3B if op < 0x3F else (op - 0x3F if op < 0x43 else (op - 0x43 if op < 0x47 else (op - 0x47 if op < 0x4B else op - 0x4B)))}
        if op == 0x84: return {code[pc + 1]}, {code[pc + 1]}  # iinc: use+def
        if op == 0xC4 and code[pc + 1] == 0x84: return {u2(code, pc + 2)}, {u2(code, pc + 2)}
        return set(), set()

    def _allocate_locals(self):
        """Liveness + doğrusal tarama: her yerel -> v0..v(pool-1)"""
        code = self.code
        # Talimat listesi
        pcs = []
        pc = 0
        while pc < len(code):
            pcs.append(pc)
            pc += instr_len(code, pc)
        # Blok başları -> bloklar
        starts = set(self._starts)
        blocks = []
        for s in self._starts:
            bl = []
            p = s
            while p < len(code):
                bl.append(p)
                if self._is_term(code[p]): break
                p += instr_len(code, p)
                if p in starts: break
            blocks.append(bl)
        succs_of = {}
        for bl in blocks:
            ss = set()
            last = bl[-1]
            _p, _push, term, succ = effect(code[last], code, last, self.cls)
            if succ: ss.update(x for x in succ if x in starts)
            nxt = last + instr_len(code, last)
            if nxt < len(code) and code[last] in (0x99, 0x9A, 0x9B, 0x9C, 0x9D, 0x9E, 0x9F,
                    0xA0, 0xA1, 0xA2, 0xA3, 0xA4, 0xA5, 0xA6, 0xAA, 0xAB, 0xC6, 0xC7):
                ss.add(nxt)
            if not term and nxt < len(code) and nxt in starts: ss.add(nxt)
            succs_of[bl[0]] = ss
        # Liveness (geriye doğru)
        live_in, live_out = {}, {}
        for bl in blocks:
            live_in[bl[0]] = set(); live_out[bl[0]] = set()
        changed = True
        while changed:
            changed = False
            for bl in reversed(blocks):
                out = set()
                for s_ in succs_of.get(bl[0], ()): out |= live_in.get(s_, set())
                inn = set(out)
                for p in reversed(bl):
                    u, d = self._local_access(code[p], p)
                    inn = (inn - d) | u
                if inn != live_in[bl[0]] or out != live_out[bl[0]]:
                    live_in[bl[0]] = inn; live_out[bl[0]] = out; changed = True
        # Talimat sonrası canlı kümeler
        live_after = {}
        for bl in blocks:
            cur = set(live_out[bl[0]])
            for p in reversed(bl):
                live_after[p] = set(cur)
                u, d = self._local_access(code[p], p)
                cur = (cur - d) | u
        # Doğrusal tarama tahsisi
        assigned, free = {}, list(range(self._local_pool_n - 1, -1, -1))
        def alloc(idx):
            if idx in assigned: return
            if not free:
                # Ölen bir yerel bul ve geri al
                for k in list(assigned):
                    if k not in live_after.get(cur_pc, set()) and k != idx:
                        free.append(assigned.pop(k)); break
                if not free: raise ConvError(f"yerel kayıt yetersiz (idx={idx})")
            assigned[idx] = f"v{free.pop()}"
        for p in pcs:
            cur_pc = p
            u, d = self._local_access(code[p], p)
            for idx in sorted(d | u):
                if idx >= self.param_slots: alloc(idx)
            # Bu talimattan sonra ölenleri serbest bırak
            for k in list(assigned):
                if k not in live_after.get(p, set()):
                    free.append(int(assigned.pop(k)[1:]))
        self._local_map = {idx: assigned.get(idx) or f"v{idx % self._local_pool_n}" for idx in range(self.param_slots, self.max_locals)}

    def translate(self):
        self._starts = self._compute_starts()
        self._allocate_locals()
        self.analyze()
        self._payloads = []
        out = []
        for start in self._starts:
            out.extend(self._translate_block(start))
        out.extend(self._payloads)
        return self._render(out)

    def _translate_block(self, start):
        code = self.code
        stack = list(self._entry.get(start, []))  # [(reg, kind)]
        lines = []
        pc = start
        first = True
        while pc < len(code):
            # Etiket sadece blok başlangıcı ve dallanma hedefi (starts) için
            if pc in self._starts or first:
                lines.append(f":pc_{pc}")
            first = False
            lines.extend(self._instr(pc, stack))
            if self._is_term(code[pc]):
                break
            pc += instr_len(code, pc)
            if pc in self._starts and pc != start:
                break
        return lines

    def _is_term(self, op):
        if op == 0xC4: return code_subop_term(self.code, self._pc) if False else False
        return op in (0x99, 0x9A, 0x9B, 0x9C, 0x9D, 0x9E, 0x9F, 0xA0, 0xA1, 0xA2, 0xA3, 0xA4,
                      0xA5, 0xA6, 0xA7, 0xAA, 0xAB, 0xAC, 0xAD, 0xAE, 0xAF, 0xB0, 0xB1, 0xBF, 0xC6, 0xC7, 0xC8)

    def _indy(self, pc, stack, popn, next_canon, push):
        code = self.code; cp = self.cls["cp"]
        idx = u2(code, pc + 1)
        bsm_idx, _nt = cp.entries[idx][1]
        sam_name, sam_desc = cp.indy_name_type(idx)
        _t, indy_desc = cp.indy_name_type(idx)
        cap_types, _, _, _, _ = parse_params(indy_desc)
        args = popn(len(cap_types)) if cap_types else []
        if bsm_idx >= len(self.cls.get("bsm", [])):
            raise ConvError(f"bootstrap index {bsm_idx} yok pc={pc}")
        bsm_ref, static_args = self.cls["bsm"][bsm_idx]
        if cp.entries[bsm_ref][0] == 15:  # MethodHandle bootstrap ref (kotlinc)
            bsm_ref = cp.entries[bsm_ref][1][1]
        bname, bdesc = cp.ref_name_type(bsm_ref)
        if bname != "metafactory" or len(static_args) != 3:
            raise ConvError(f"desteklenmeyen bootstrap: {bname}{bdesc} pc={pc}")
        sam_mt, impl_mh, _inst = static_args
        sam_desc = cp.utf8(cp.entries[sam_mt][1])  # SAM metot tipi (MethodType)
        key = (impl_mh, sam_name, sam_desc, indy_desc)
        if key in self._lambda_cache:
            cname = self._lambda_cache[key]
        else:
            self._lambda_counter += 1
            text, cname = _gen_lambda_class(cp, sam_name, sam_desc, indy_desc, impl_mh, self._lambda_counter)
            self._lambda_classes.append(text)
            self._lambda_cache[key] = cname
        lines = []
        r = next_canon()
        lines.append(f"new-instance {r}, {cname}")
        if args:
            # move ile kopyala (baksmali deseni): r kalır, ctor çağrısı kopyayı tüketir.
            # Geçici kayıt: stack penceresinde r'nin üstündeki slot (JVM max_stack garantisi)
            depth = sum(slots_of(k) for _r, k in stack)
            tmp = self.canon(depth + 1)
            lines.append(f"move-object {tmp}, {r}")
            all_regs = ", ".join([tmp] + [a[0] for a in args])
            lines.append(f"invoke-direct {{{all_regs}}}, {cname}-><init>({''.join(cap_types)})V")
        else:
            lines.append(f"invoke-direct {{{r}}}, {cname}-><init>()V")
        push(r, "R")
        return lines

    def _instr(self, pc, stack):
        self._pc = pc
        code = self.code; op = code[pc]; cp = self.cls["cp"]
        lines = []

        def pop():
            if not stack: raise ConvError(f"{self.name}{self.desc}: stack boş pc={pc}")
            return stack.pop()
        def popn(n):
            vals = [pop() for _ in range(n)]
            return list(reversed(vals))
        def push(reg, kind): stack.append((reg, kind))
        def next_canon():
            return self.canon(sum(slots_of(k) for _r, k in stack))
        def mv(kind): return "move-wide" if kind in ("J", "D") else ("move-object" if kind == "R" else "move")

        if op == 0x00: pass
        elif op == 0x01:
            r = next_canon(); lines.append(f"const/4 {r}, 0"); push(r, "R")
        elif 0x02 <= op <= 0x08:
            r = next_canon(); lines.append(f"const/4 {r}, {op - 0x03}"); push(r, "I")
        elif op in (0x09, 0x0A):
            r = next_canon(); lines.append(f"const-wide/16 {r}, {op - 0x09}"); push(r, "J")
        elif op in (0x0B, 0x0C, 0x0D):
            r = next_canon(); lines.append(f"const/4 {r}, {float(op - 0x0B)}f"); push(r, "F")
        elif op in (0x0E, 0x0F):
            r = next_canon(); lines.append(f"const-wide/high16 {r}, {double_high16(float(op - 0x0E))}"); push(r, "D")
        elif op == 0x10:
            r = next_canon(); lines.append(f"const/16 {r}, {i1(code, pc + 1)}"); push(r, "I")
        elif op == 0x11:
            r = next_canon(); lines.append(f"const {r}, {i2(code, pc + 1)}"); push(r, "I")
        elif op == 0x12:
            self._ldc(pc, code[pc + 1], stack, lines)
        elif op == 0x13:
            self._ldc(pc, u2(code, pc + 1), stack, lines)
        elif op == 0x14:
            idx = u2(code, pc + 1); e = cp.entries[idx]
            r = next_canon()
            if e[0] == 5: lines.append(f"const-wide {r}, {hex(e[1]) if e[1] >= 0 else '-' + hex(-e[1])}"); push(r, "J")
            elif e[0] == 6: lines.append(f"const-wide/high16 {r}, {double_high16(e[1])}"); push(r, "D")
            else: raise ConvError(f"ldc2_w CP {e[0]} pc={pc}")
        elif op in (0x15, 0x16, 0x17, 0x18, 0x19):
            k = {0x15: "I", 0x16: "J", 0x17: "F", 0x18: "D", 0x19: "R"}[op]
            push(self.local_reg(code[pc + 1]), k)
        elif 0x1A <= op <= 0x2D:
            grp = [(0x1A, "I"), (0x1E, "J"), (0x22, "F"), (0x26, "D"), (0x2A, "R")]

            base, k = next((b, v) for b, v in grp if b <= op < b + 4)
            push(self.local_reg(op - base), k)
        elif op in (0x36, 0x37, 0x38, 0x39, 0x3A):
            k = {0x36: "I", 0x37: "J", 0x38: "F", 0x39: "D", 0x3A: "R"}[op]
            v = pop(); lines.append(f"{mv(k)} {self.local_reg(code[pc + 1])}, {v[0]}")
        elif 0x3B <= op <= 0x4E:
            grp = [(0x3B, "I"), (0x3F, "J"), (0x43, "F"), (0x47, "D"), (0x4B, "R")]
            base, k = next((b, v) for b, v in grp if b <= op < b + 4)
            v = pop(); lines.append(f"{mv(k)} {self.local_reg(op - base)}, {v[0]}")
        elif op in (0x2E, 0x2F, 0x30, 0x31, 0x32, 0x33, 0x34, 0x35):
            arr, idxv = popn(2)
            k = {0x2E: "I", 0x2F: "J", 0x30: "F", 0x31: "D", 0x32: "R", 0x33: "I", 0x34: "I", 0x35: "I"}[op]
            r = next_canon()
            opname = {0x2E: "aget", 0x2F: "aget-wide", 0x30: "aget", 0x31: "aget-wide", 0x32: "aget-object",
                      0x33: "aget-byte", 0x34: "aget-char", 0x35: "aget-short"}[op]
            lines.append(f"{opname} {r}, {arr[0]}, {idxv[0]}"); push(r, k)
        elif op in (0x4F, 0x50, 0x51, 0x52, 0x53, 0x54, 0x55, 0x56):
            arr, idxv, val = popn(3)
            opname = {0x4F: "aput", 0x50: "aput-wide", 0x51: "aput", 0x52: "aput-wide", 0x53: "aput-object",
                      0x54: "aput-byte", 0x55: "aput-char", 0x56: "aput-short"}[op]
            lines.append(f"{opname} {arr[0]}, {idxv[0]}, {val[0]}")
        elif op == 0x57: pop()
        elif op == 0x58:
            a = pop(); b = pop()
        elif op == 0x59:
            r, k = stack[-1]; nr = next_canon()
            lines.append(f"{mv(k)} {nr}, {r}"); push(nr, k)
        elif op == 0x5A:
            r2, k2 = stack[-2]
            nr = next_canon(); lines.append(f"{mv(k2)} {nr}, {r2}"); push(nr, k2)
        elif op == 0x5B:
            # [.., v2, v1] -> [.., v1, v2, v1]
            r1, k1 = stack[-1]; r2, k2 = stack[-2]
            nr = next_canon(); lines.append(f"{mv(k1)} {nr}, {r1}")
            stack.pop(); stack.pop()
            push(r1, k1); push(r2, k2); push(nr, k1)
        elif op == 0x5C:
            if stack[-1][1] in ("J", "D"):
                r, k = stack[-1]; nr = next_canon()
                lines.append(f"{mv(k)} {nr}, {r}"); push(nr, k)
            else:
                r1, k1 = stack[-1]; r2, k2 = stack[-2]
                nr1 = next_canon(); lines.append(f"{mv(k1)} {nr1}, {r1}")
                nr2 = next_canon(); lines.append(f"{mv(k2)} {nr2}, {r2}")
                stack.pop(); stack.pop()
                push(nr1, k1); push(nr2, k2)
        elif op == 0x5D:
            # [.., v2, v1] -> [.., v1, v2, v1]  (v1 wide ise: [.., v1] -> [.., v1, v1])
            if stack[-1][1] in ("J", "D"):
                r, k = stack[-1]; nr = next_canon()
                lines.append(f"{mv(k)} {nr}, {r}"); push(nr, k)
            else:
                r1, k1 = stack[-1]; r2, k2 = stack[-2]
                nr = next_canon(); lines.append(f"{mv(k1)} {nr}, {r1}")
                stack.pop(); stack.pop()
                push(r1, k1); push(r2, k2); push(nr, k1)
        elif op == 0x5E:
            # [.., v2, v1] -> [.., v1, v2, v1, v2]
            if stack[-1][1] in ("J", "D"):
                r, k = stack[-1]; nr = next_canon()
                lines.append(f"{mv(k)} {nr}, {r}"); push(nr, k)
            else:
                r1, k1 = stack[-1]; r2, k2 = stack[-2]
                nr1 = next_canon(); lines.append(f"{mv(k1)} {nr1}, {r1}")
                nr2 = next_canon(); lines.append(f"{mv(k2)} {nr2}, {r2}")
                stack.pop(); stack.pop()
                push(nr1, k1); push(nr2, k2)
        elif op == 0x5F:
            a = stack.pop(); b = stack.pop(); stack.append(a); stack.append(b)
        elif 0x60 <= op <= 0x83:
            tbl = {0x60: ("add-int", "I"), 0x61: ("add-long", "J"), 0x62: ("add-float", "F"), 0x63: ("add-double", "D"),
                   0x64: ("sub-int", "I"), 0x65: ("sub-long", "J"), 0x66: ("sub-float", "F"), 0x67: ("sub-double", "D"),
                   0x68: ("mul-int", "I"), 0x69: ("mul-long", "J"), 0x6A: ("mul-float", "F"), 0x6B: ("mul-double", "D"),
                   0x6C: ("div-int", "I"), 0x6D: ("div-long", "J"), 0x6E: ("div-float", "F"), 0x6F: ("div-double", "D"),
                   0x70: ("rem-int", "I"), 0x71: ("rem-long", "J"), 0x72: ("rem-float", "F"), 0x73: ("rem-double", "D"),
                   0x74: ("neg-int", "I"), 0x75: ("neg-long", "J"), 0x76: ("neg-float", "F"), 0x77: ("neg-double", "D"),
                   0x78: ("shl-int", "I"), 0x79: ("shl-long", "J"), 0x7A: ("shr-int", "I"), 0x7B: ("shr-long", "J"),
                   0x7C: ("ushr-int", "I"), 0x7D: ("ushr-long", "J"), 0x7E: ("and-int", "I"), 0x7F: ("and-long", "J"),
                   0x80: ("ior-int", "I"), 0x81: ("ior-long", "J"), 0x82: ("xor-int", "I"), 0x83: ("xor-long", "J")}
            name, k = tbl[op]
            if name.startswith("neg-"):
                a = pop(); lines.append(f"{name} {a[0]}, {a[0]}"); push(a[0], k)
            else:
                a, b = popn(2); lines.append(f"{name} {a[0]}, {a[0]}, {b[0]}"); push(a[0], k)
        elif op == 0x84:
            lines.append(f"add-int/lit16 {self.local_reg(code[pc + 1])}, {self.local_reg(code[pc + 1])}, {i1(code, pc + 2)}")
        elif 0x85 <= op <= 0x93:
            tbl = {0x85: ("int-to-long", "J"), 0x86: ("int-to-float", "F"), 0x87: ("int-to-double", "D"),
                   0x88: ("long-to-int", "I"), 0x89: ("long-to-float", "F"), 0x8A: ("long-to-double", "D"),
                   0x8B: ("float-to-int", "I"), 0x8C: ("float-to-long", "J"), 0x8D: ("float-to-double", "D"),
                   0x8E: ("double-to-int", "I"), 0x8F: ("double-to-long", "J"), 0x90: ("double-to-float", "F"),
                   0x91: ("int-to-byte", "I"), 0x92: ("int-to-char", "I"), 0x93: ("int-to-short", "I")}
            name, k = tbl[op]; a = pop(); lines.append(f"{name} {a[0]}, {a[0]}"); push(a[0], k)
        elif op == 0x94:
            a, b = popn(2); lines.append(f"cmp-long {a[0]}, {a[0]}, {b[0]}"); push(a[0], "I")
        elif op in (0x95, 0x96):
            a, b = popn(2); lines.append(f"{'cmpl' if op == 0x95 else 'cmpg'}-float {a[0]}, {a[0]}, {b[0]}"); push(a[0], "I")
        elif op in (0x97, 0x98):
            a, b = popn(2); lines.append(f"{'cmpl' if op == 0x97 else 'cmpg'}-double {a[0]}, {a[0]}, {b[0]}"); push(a[0], "I")
        elif 0x99 <= op <= 0xA6:
            tgt = pc + i2(code, pc + 1)
            if op in (0x99, 0x9A, 0x9B, 0x9C, 0x9D, 0x9E):
                a = pop()
                nm = {0x99: "if-eqz", 0x9A: "if-nez", 0x9B: "if-ltz", 0x9C: "if-gez", 0x9D: "if-gtz", 0x9E: "if-lez"}[op]
                lines.append(f"{nm} {a[0]}, :pc_{tgt}")
            elif op in (0x9F, 0xA0, 0xA1, 0xA2, 0xA3, 0xA4):
                a, b = popn(2)
                nm = {0x9F: "if-eq", 0xA0: "if-ne", 0xA1: "if-lt", 0xA2: "if-ge", 0xA3: "if-gt", 0xA4: "if-le"}[op]
                lines.append(f"{nm} {a[0]}, {b[0]}, :pc_{tgt}")
            else:
                a, b = popn(2)
                nm = {0xA5: "if-acmpeq", 0xA6: "if-acmpne"}[op]
                lines.append(f"{nm} {a[0]}, {b[0]}, :pc_{tgt}")
        elif op == 0xA7:
            lines.append(f"goto :pc_{pc + i2(code, pc + 1)}")
        elif op == 0xAA:
            p = switch_pad(code, pc)
            low, high = i4(code, p + 4), i4(code, p + 8)
            idx = pop()
            lines.append(f"packed-switch {idx[0]}, :pswitch_data_{pc}")
            payload = [f":pswitch_data_{pc}", f".packed-switch {low}"]
            for k in range(high - low + 1):
                payload.append(f"    :pc_{pc + i4(code, p + 12 + 4 * k)}")
            payload.append(".end packed-switch")
            self._payloads.extend(payload)
        elif op == 0xAB:
            p = switch_pad(code, pc)
            idx = pop()
            lines.append(f"sparse-switch {idx[0]}, :sswitch_data_{pc}")
            payload = [f":sswitch_data_{pc}", ".sparse-switch"]
            for k in range(i4(code, p + 4)):
                payload.append(f"    {i4(code, p + 8 + 8 * k)}: :pc_{pc + i4(code, p + 8 + 8 * k + 4)}")
            payload.append(".end sparse-switch")
            self._payloads.extend(payload)
        elif op in (0xAC, 0xAD, 0xAE, 0xAF, 0xB0):
            if op == 0xB0:
                a = pop(); lines.append(f"return {a[0]}")
            elif op == 0xAC:
                a = pop(); lines.append(f"return {a[0]}")
            elif op == 0xAE:
                a = pop(); lines.append(f"return {a[0]}")
            else:
                a = pop(); lines.append(f"return-wide {a[0]}")
        elif op == 0xB1:
            lines.append("return-void")
        elif op == 0xB2:
            clsname = cp.ref_class_name(u2(code, pc + 1)); fname, fdesc = cp.ref_name_type(u2(code, pc + 1))
            k = parse_type(fdesc, 0)[2]; r = next_canon()
            nm = {"J": "sget-wide", "D": "sget-wide", "R": "sget-object"}.get(k, "sget")
            lines.append(f"{nm} {r}, {clsname}->{fname}:{fdesc}"); push(r, k)
        elif op == 0xB3:
            clsname = cp.ref_class_name(u2(code, pc + 1)); fname, fdesc = cp.ref_name_type(u2(code, pc + 1))
            v = pop(); k = parse_type(fdesc, 0)[2]
            nm = {"J": "sput-wide", "D": "sput-wide", "R": "sput-object"}.get(k, "sput")
            lines.append(f"{nm} {clsname}->{fname}:{fdesc}, {v[0]}")
        elif op == 0xB4:
            clsname = cp.ref_class_name(u2(code, pc + 1)); fname, fdesc = cp.ref_name_type(u2(code, pc + 1))
            obj = pop(); k = parse_type(fdesc, 0)[2]; r = next_canon()
            nm = {"J": "iget-wide", "D": "iget-wide", "R": "iget-object"}.get(k, "iget")
            lines.append(f"{nm} {r}, {obj[0]}, {clsname}->{fname}:{fdesc}"); push(r, k)
        elif op == 0xB5:
            clsname = cp.ref_class_name(u2(code, pc + 1)); fname, fdesc = cp.ref_name_type(u2(code, pc + 1))
            val, obj = popn(2); k = parse_type(fdesc, 0)[2]
            nm = {"J": "iput-wide", "D": "iput-wide", "R": "iput-object"}.get(k, "iput")
            lines.append(f"{nm} {obj[0]}, {val[0]}, {clsname}->{fname}:{fdesc}")
        elif op in (0xB6, 0xB7, 0xB8, 0xB9):
            clsname = cp.ref_class_name(u2(code, pc + 1)); mname, mdesc = cp.ref_name_type(u2(code, pc + 1))
            pts, pkinds, _ps, _ret, rk = parse_params(mdesc)
            args = popn(len(pts)) if pts else []
            if op == 0xB8:
                regs = ", ".join(a[0] for a in args)
                lines.append(f"invoke-static {{{regs}}}, {clsname}->{mname}{mdesc}")
            else:
                recv = pop()
                all_regs = [recv[0]] + [a[0] for a in args]
                if op == 0xB6: kind = "invoke-virtual"
                elif op == 0xB9: kind = "invoke-interface"
                else: kind = "invoke-direct" if (mname == "<init>" or clsname == self.cls["this"]) else "invoke-super"
                lines.append(f"{kind} {{{', '.join(all_regs)}}}, {clsname}->{mname}{mdesc}")
            if rk != "V":
                r = next_canon(); push(r, rk)
        elif op == 0xBA:
            lines.extend(self._indy(pc, stack, popn, next_canon, push))
        elif op == 0xBB:
            r = next_canon(); lines.append(f"new-instance {r}, {cp.class_smali(u2(code, pc + 1))}"); push(r, "R")
        elif op == 0xBC:
            prim = {4: "[Z", 5: "[B", 6: "[C", 7: "[D", 8: "[F", 9: "[I", 10: "[J", 11: "[S"}[code[pc + 1]]
            cnt = pop(); r = next_canon()
            lines.append(f"new-array {r}, {cnt[0]}, {prim}"); push(r, "R")
        elif op == 0xBD:
            cnt = pop(); r = next_canon()
            lines.append(f"new-array {r}, {cnt[0]}, {cp.class_smali(u2(code, pc + 1))}"); push(r, "R")
        elif op == 0xBE:
            a = pop(); lines.append(f"array-length {a[0]}, {a[0]}"); push(a[0], "I")
        elif op == 0xBF:
            a = pop(); lines.append(f"throw {a[0]}")
        elif op == 0xC0:
            a = pop(); lines.append(f"check-cast {a[0]}, {cp.class_smali(u2(code, pc + 1))}"); push(a[0], "R")
        elif op == 0xC1:
            a = pop(); lines.append(f"instance-of {a[0]}, {a[0]}, {cp.class_smali(u2(code, pc + 1))}"); push(a[0], "I")
        elif op == 0xC2:
            a = pop(); lines.append(f"monitor-enter {a[0]}")
        elif op == 0xC3:
            a = pop(); lines.append(f"monitor-exit {a[0]}")
        elif op == 0xC6:
            a = pop(); lines.append(f"if-eqz {a[0]}, :pc_{pc + i2(code, pc + 1)}")
        elif op == 0xC7:
            a = pop(); lines.append(f"if-nez {a[0]}, :pc_{pc + i2(code, pc + 1)}")
        elif op == 0xC8:
            lines.append(f"goto :pc_{pc + 4 + i4(code, pc + 2)}")
        elif op == 0xC4:
            n = code[pc + 1]
            if n in (0x15, 0x16, 0x17, 0x18, 0x19):
                k = {0x15: "I", 0x16: "J", 0x17: "F", 0x18: "D", 0x19: "R"}[n]
                push(self.local_reg(u2(code, pc + 2)), k)
            elif n in (0x36, 0x37, 0x38, 0x39, 0x3A):
                k = {0x36: "I", 0x37: "J", 0x38: "F", 0x39: "D", 0x3A: "R"}[n]
                v = pop(); lines.append(f"{mv(k)} {self.local_reg(u2(code, pc + 2))}, {v[0]}")
            elif n == 0x84:
                idx = u2(code, pc + 2)
                lines.append(f"add-int/lit16 {self.local_reg(idx)}, {self.local_reg(idx)}, {i2(code, pc + 4)}")
            else:
                raise ConvError(f"wide alt-op {hex(n)} pc={pc}")
        elif op == 0xC5:
            raise ConvError(f"multianewarray desteklenmiyor pc={pc}")
        elif op in (0xA8, 0xA9, 0xC9):
            raise ConvError(f"jsr/ret desteklenmiyor pc={pc}")
        else:
            raise ConvError(f"desteklenmeyen opcode {hex(op)} pc={pc} ({self.name}{self.desc})")
        return lines

    def _ldc(self, pc, idx, stack, lines):
        cp = self.cls["cp"]; e = cp.entries[idx]
        r = self.canon(sum(slots_of(k) for _rr, k in stack))
        if e[0] == 1:
            lines.append(f"const-string {r}, {smali_str(cp.utf8(idx))}"); stack.append((r, "R"))
        elif e[0] == 3:
            lines.append(f"const/16 {r}, {e[1]}"); stack.append((r, "I"))
        elif e[0] == 4:
            lines.append(f"const {r}, {e[1]}"); stack.append((r, "F"))
        elif e[0] == 7:
            lines.append(f"const-class {r}, {cp.class_smali(e[1])}"); stack.append((r, "R"))
        elif e[0] == 8:
            lines.append(f"const-string {r}, {smali_str(cp.utf8(e[1]))}"); stack.append((r, "R"))
        else:
            raise ConvError(f"ldc CP etiketi {e[0]} pc={pc}")

    def _render(self, out):
        # Smali 2.0.2 sözdizimi: .try yok; her .catch kendi aralığını taşır:
        #   .catch LType; { :pc_start .. :pc_end } :pc_handler
        # .catch satırları, end etiketi ÖNCESİNE yazılır.
        groups = {}
        for (s, e, h, t) in self.excs:
            groups.setdefault((s, e), []).append((h, t))
        res = []
        for line in out:
            if line.startswith(":pc_"):
                pc = int(line[4:])
                for (s, e) in sorted(groups):
                    if e == pc:
                        for (h, t) in groups[(s, e)]:
                            if t == 0:
                                res.append(f".catchall {{ :pc_{s} .. :pc_{e} }} :pc_{h}")
                            else:
                                res.append(f".catch {self.cls['cp'].class_smali(t)} {{ :pc_{s} .. :pc_{e} }} :pc_{h}")
            res.append(line)
        return res

def code_subop_term(code, pc):
    return False

def convert_class(path, outdir):
    cls = read_class(path)
    outpath = os.path.join(outdir, cls["this"].replace("/", os.sep) + ".smali")
    os.makedirs(os.path.dirname(outpath), exist_ok=True)
    lines = []
    lines.append(f".class {flags_str(cls['access'])} L{cls['this']};")
    if cls["super"]:
        lines.append(f".super L{cls['super']};")
    for iface in cls["ifaces"]:
        lines.append(f".implements L{iface};")
    lines.append("")
    for fa, fname, fdesc in cls["fields"]:
        fl = flags_str(fa)
        lines.append(f".field {fl} {fname}:{fdesc}" if fl else f".field {fname}:{fdesc}")
    for mflags, mname, mdesc, code in cls["methods"]:
        lines.append("")
        ml = flags_str(mflags)
        if mname == "<clinit>":
            lines.append(f".method static constructor <clinit>()V")
        elif mname == "<init>":
            lines.append(f".method {ml} constructor <init>{mdesc}" if ml else f".method constructor <init>{mdesc}")
        else:
            lines.append(f".method {ml} {mname}{mdesc}" if ml else f".method {mname}{mdesc}")
        if code is None:
            lines.append(".end method")
            continue
        t = Translator(cls, mflags, mname, mdesc, code)
        body = t.translate()
        lines.append(f"    .registers {t.registers}")
        for b in body:
            if b.startswith(".") or b.startswith(":"):
                lines.append(b)
            else:
                lines.append("    " + b)
        lines.append(".end method")
        # Lambda sınıflarını ayrı dosyalar olarak yaz
        for text in t._lambda_classes:
            first = text.splitlines()[0]  # .class L...;
            cname = first.split()[-1].rstrip(";")
            lp = os.path.join(outdir, cname[1:].replace("/", os.sep) + ".smali")
            os.makedirs(os.path.dirname(lp), exist_ok=True)
            with open(lp, "w") as lf:
                lf.write(text)
    with open(outpath, "w") as f:
        f.write("\n".join(lines) + "\n")
    return outpath

def main():
    if len(sys.argv) != 3:
        print("Kullanım: class2smali.py <classes-dir> <smali-out-dir>"); sys.exit(2)
    for root, _dirs, files in os.walk(sys.argv[1]):
        for fn in files:
            if fn.endswith(".class"):
                try:
                    convert_class(os.path.join(root, fn), sys.argv[2])
                except ConvError as e:
                    print(f"HATA: {fn}: {e}", file=sys.stderr); sys.exit(1)
    print("class2smali tamamlandı")


# ---------------------------------------------------------------------------
# invokedynamic (LambdaMetafactory) -> sentetik lambda sınıfı
# ---------------------------------------------------------------------------
WRAP = {  # primitive kind -> (wrapper class, valueOf, xxxValue)
    "I": ("Ljava/lang/Integer;", "Ljava/lang/Integer;->valueOf(I)Ljava/lang/Integer;", "Ljava/lang/Integer;->intValue()I"),
    "J": ("Ljava/lang/Long;", "Ljava/lang/Long;->valueOf(J)Ljava/lang/Long;", "Ljava/lang/Long;->longValue()J"),
    "F": ("Ljava/lang/Float;", "Ljava/lang/Float;->valueOf(F)Ljava/lang/Float;", "Ljava/lang/Float;->floatValue()F"),
    "D": ("Ljava/lang/Double;", "Ljava/lang/Double;->valueOf(D)Ljava/lang/Double;", "Ljava/lang/Double;->doubleValue()D"),
    "Z": ("Ljava/lang/Boolean;", "Ljava/lang/Boolean;->valueOf(Z)Ljava/lang/Boolean;", "Ljava/lang/Boolean;->booleanValue()Z"),
    "C": ("Ljava/lang/Character;", "Ljava/lang/Character;->valueOf(C)Ljava/lang/Character;", "Ljava/lang/Character;->charValue()C"),
    "B": ("Ljava/lang/Byte;", "Ljava/lang/Byte;->valueOf(B)Ljava/lang/Byte;", "Ljava/lang/Byte;->byteValue()B"),
    "S": ("Ljava/lang/Short;", "Ljava/lang/Short;->valueOf(S)Ljava/lang/Short;", "Ljava/lang/Short;->shortValue()S"),
}

def _type_kind(t):
    if t.startswith("L") or t.startswith("["): return "R"
    return {"I": "I", "J": "J", "F": "F", "D": "D", "Z": "I", "C": "I", "B": "I", "S": "I", "V": "V"}[t]

def _type_slots(t):
    return 2 if t in ("J", "D") else 1

def _move_result(kind):
    return "move-result-wide" if kind in ("J", "D") else ("move-result-object" if kind == "R" else "move-result")

def _gen_lambda_class(cp, sam_name, sam_desc, indy_desc, mh_idx, counter):
    """LambdaMetafactory.metafactory için sentetik lambda sınıfı üret.
    mh_idx: MethodHandle CP girdisi (tag 15)."""
    mh = cp.entries[mh_idx]
    if mh[0] != 15:
        raise ConvError("lambda impl MethodHandle değil")
    mh_kind = mh[1][0]
    ref_idx = mh[1][1]
    owner = cp.utf8(cp.entries[cp.entries[ref_idx][1][0]][1])
    impl_class = "L" + owner + ";"
    impl_name, impl_desc = cp.ref_name_type(ref_idx)
    iface = parse_params(indy_desc)[3]
    if not iface.startswith("L"):
        raise ConvError(f"lambda dönüş tipi arayüz değil: {indy_desc}")
    impl_types, _, _, impl_ret, _ = parse_params(impl_desc)
    cap_types, _, _, _, _ = parse_params(indy_desc)
    ncap = len(cap_types)
    sam_types, _, _, sam_ret, _ = parse_params(sam_desc)
    if len(impl_types) != ncap + len(sam_types):
        raise ConvError(f"lambda parametre uyuşmazlığı: impl={impl_desc} indy={indy_desc} sam={sam_desc}")
    impl_sam_types = impl_types[ncap:]
    cname = f"L{owner}$lambda${counter};"

    lines = []
    lines.append(f".class public final {cname}")
    lines.append(".super Ljava/lang/Object;")
    lines.append(f".implements {iface}")
    lines.append("")
    for i, ct in enumerate(cap_types):
        lines.append(f".field private final cap{i}:{ct}")
    # Constructor
    lines.append("")
    lines.append(f".method public constructor <init>({''.join(cap_types)})V")
    lines.append(f"    .registers {1 + sum(_type_slots(t) for t in cap_types)}")
    lines.append("    invoke-direct {p0}, Ljava/lang/Object;-><init>()V")
    slot = 1
    for i, ct in enumerate(cap_types):
        nm = "iput-wide" if ct in ("J", "D") else ("iput-object" if _type_kind(ct) == "R" else "iput")
        lines.append(f"    {nm} p{slot}, p0, {cname}->cap{i}:{ct}")
        slot += _type_slots(ct)
    lines.append("    return-void")
    lines.append(".end method")
    # SAM metodu
    lines.append("")
    lines.append(f".method public {sam_name}{sam_desc}")
    param_slots = 1 + sum(_type_slots(t) for t in sam_types)
    all_slots = sum(_type_slots(t) for t in impl_types)
    lines.append(f"    .registers {param_slots + all_slots + 4}")
    alloc = [param_slots]  # v tabanı = param_slots (p kayıtlarından sonra)
    def av(t):
        r = f"v{alloc[0]}"; alloc[0] += _type_slots(t); return r
    args = []
    # 1) captured alanları yükle
    for i, ct in enumerate(cap_types):
        r = av(ct)
        nm = "iget-wide" if ct in ("J", "D") else ("iget-object" if _type_kind(ct) == "R" else "iget")
        lines.append(f"    {nm} {r}, p0, {cname}->cap{i}:{ct}")
        args.append(r)
    # 2) SAM parametrelerini impl tiplerine dönüştür
    p = 1
    for st, it in zip(sam_types, impl_sam_types):
        sk, ik = _type_kind(st), _type_kind(it)
        if st == it:
            args.append(f"p{p}"); p += _type_slots(st); continue
        r = av(it)
        if sk == "R" and ik in WRAP and st.startswith("L"):
            w, _vo, getter = WRAP[ik]
            lines.append(f"    move-object {r}, p{p}")
            lines.append(f"    check-cast {r}, {w}")
            lines.append(f"    invoke-virtual {{{r}}}, {getter}")
            lines.append(f"    {_move_result(ik)} {r}")  # move-result r: r'ye yazılır
        elif sk in WRAP and ik == "R" and it.startswith("L"):
            w, setter, _g = WRAP[sk]
            lines.append(f"    invoke-static {{p{p}}}, {setter}")
            lines.append(f"    {_move_result('R')} {r}")
        elif sk == "R" and ik == "R":
            lines.append(f"    move-object {r}, p{p}")
            lines.append(f"    check-cast {r}, {it}")
        else:
            raise ConvError(f"lambda tip dönüşümü desteklenmiyor: {st} -> {it}")
        args.append(r)
        p += _type_slots(st)
    # 3) impl çağrısı
    if mh_kind == 6:  # STATIC
        lines.append(f"    invoke-static {{{', '.join(args)}}}, {impl_class}->{impl_name}{impl_desc}")
    elif mh_kind == 5:  # INSTANCE: ilk argüman alıcı
        lines.append(f"    invoke-virtual {{{', '.join(args)}}}, {impl_class}->{impl_name}{impl_desc}")
    else:
        raise ConvError(f"lambda MethodHandle kind {mh_kind} desteklenmiyor")
    # 4) dönüş dönüşümü
    if impl_ret == "V":
        if sam_ret != "V":
            raise ConvError("lambda: void impl, non-void SAM")
        lines.append("    return-void")
    else:
        r = av(impl_ret)
        lines.append(f"    {_move_result(_type_kind(impl_ret))} {r}")
        ik2, sk2 = _type_kind(impl_ret), _type_kind(sam_ret)
        if impl_ret == sam_ret:
            pass
        elif ik2 in WRAP and sk2 == "R" and sam_ret.startswith("L"):
            w, setter, _g = WRAP[ik2]
            lines.append(f"    invoke-static {{{r}}}, {setter}")
            lines.append(f"    {_move_result('R')} {r}")
        elif ik2 == "R" and sk2 in WRAP and impl_ret.startswith("L"):
            w, _vo, getter = WRAP[sk2]
            lines.append(f"    check-cast {r}, {w}")
            lines.append(f"    invoke-virtual {{{r}}}, {getter}")
            lines.append(f"    {_move_result(sk2)} {r}")
        elif ik2 == "R" and sk2 == "R":
            lines.append(f"    check-cast {r}, {sam_ret}")
        else:
            raise ConvError(f"lambda dönüş dönüşümü desteklenmiyor: {impl_ret} -> {sam_ret}")
        lines.append(f"    {'return-wide' if sk2 in ('J','D') else ('return-object' if sk2 == 'R' else 'return')} {r}")
    lines.append(".end method")
    return "\n".join(lines) + "\n", cname

if __name__ == "__main__":
    main()
