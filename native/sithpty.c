/* sithpty <cols> <rows> <program> [args]: runs a program on a pty of its own and carries it over stdin and stdout.
   Frames both ways: type (1 byte), length (4, big endian), data. 0 data, 1 resize (cols, rows as 16 bit), 3 exit (code).
   Plain system calls and no libc, so the one static file runs on Android and on Linux alike. arm64, arm and x86_64: see build.sh. */
typedef unsigned char u8; typedef long L;
#if defined(__aarch64__)
static L sc6(L n, L a, L b, L c, L d, L e, L f) {
  register L x8 __asm__("x8") = n, x0 __asm__("x0") = a, x1 __asm__("x1") = b, x2 __asm__("x2") = c, x3 __asm__("x3") = d, x4 __asm__("x4") = e, x5 __asm__("x5") = f;
  __asm__ volatile("svc 0" : "+r"(x0) : "r"(x8), "r"(x1), "r"(x2), "r"(x3), "r"(x4), "r"(x5) : "memory", "cc"); return x0;
}
enum { DUP3 = 24, IOCTL = 29, OPENAT = 56, CLOSE = 57, READ = 63, WRITE = 64, PPOLL = 73, EXIT = 94, KILL = 129, SIGACTION = 134, SIGMASK = 135, SETSID = 157, CLONE = 220, EXECVE = 221, MMAP = 222, WAIT4 = 260 };
__asm__(".globl _start\n_start: mov x29, #0\n mov x30, #0\n mov x0, sp\n and sp, x0, #-16\n bl start\n");
#elif defined(__arm__)
static L sc6(L n, L a, L b, L c, L d, L e, L f) {
  register L r7 __asm__("r7") = n, r0 __asm__("r0") = a, r1 __asm__("r1") = b, r2 __asm__("r2") = c, r3 __asm__("r3") = d, r4 __asm__("r4") = e, r5 __asm__("r5") = f;
  __asm__ volatile("svc 0" : "+r"(r0) : "r"(r7), "r"(r1), "r"(r2), "r"(r3), "r"(r4), "r"(r5) : "memory", "cc"); return r0;
}
enum { DUP3 = 358, IOCTL = 54, OPENAT = 322, CLOSE = 6, READ = 3, WRITE = 4, PPOLL = 336, EXIT = 248, KILL = 37, SIGACTION = 174, SIGMASK = 175, SETSID = 66, CLONE = 120, EXECVE = 11, MMAP = 192, WAIT4 = 114 };
__asm__(".globl _start\n_start: mov fp, #0\n mov lr, #0\n mov r0, sp\n bic sp, sp, #15\n bl start\n");
#elif defined(__x86_64__)
static L sc6(L n, L a, L b, L c, L d, L e, L f) {
  register L r10 __asm__("r10") = d, r8 __asm__("r8") = e, r9 __asm__("r9") = f; L r;
  __asm__ volatile("syscall" : "=a"(r) : "a"(n), "D"(a), "S"(b), "d"(c), "r"(r10), "r"(r8), "r"(r9) : "rcx", "r11", "memory", "cc"); return r;
}
enum { DUP3 = 292, IOCTL = 16, OPENAT = 257, CLOSE = 3, READ = 0, WRITE = 1, PPOLL = 271, EXIT = 231, KILL = 62, SIGACTION = 13, SIGMASK = 14, SETSID = 112, CLONE = 56, EXECVE = 59, MMAP = 9, WAIT4 = 61 };
__asm__(".globl _start\n_start: xor %ebp, %ebp\n mov %rsp, %rdi\n and $-16, %rsp\n call start\n");
#endif
static L sc(L n, L a, L b, L c, L d, L e) { return sc6(n, a, b, c, d, e, 0); }
struct pfd { int fd; short ev, re; }; struct ts { L s, n; }; struct ws { unsigned short r, c, x, y; }; struct act { void *h; unsigned long f; void *rest; unsigned long m; };
/* Buffers are mapped, not .bss: a zero-length data segment faults under some loaders. */
static L map(L n) { return sc6(MMAP, 0, n, 3, 0x22, -1, 0); }
static int put(int fd, const u8 *b, L n) { while (n > 0) { L w = sc(WRITE, fd, (L)b, n, 0, 0); if (w == -4) continue; if (w == -11) { struct pfd p = {fd, 4, 0}; sc(PPOLL, (L)&p, 1, 0, 0, 0); continue; } if (w <= 0) return 0; b += w; n -= w; } return 1; }
static int get(int fd, u8 *b, L n) { while (n > 0) { L r = sc(READ, fd, (L)b, n, 0, 0); if (r == -4) continue; if (r <= 0) return 0; b += r; n -= r; } return 1; }
static int num(const char *s) { int v = 0; while (*s >= '0' && *s <= '9') v = v * 10 + *s++ - '0'; return v; }
static void size(int m, int c, int r) { if (c < 1 || r < 1 || c > 1000 || r > 1000) return; struct ws w = {r, c, 0, 0}; sc(IOCTL, m, 0x5414, (L)&w, 0, 0); }
static int frame(int type, u8 *b, L n) { b[0] = type; b[1] = n >> 24; b[2] = n >> 16; b[3] = n >> 8; b[4] = n; return put(1, b, n + 5); }
static void say(u8 *out, const char *s) { L n = 0; while (s[n]) { out[5 + n] = s[n]; n++; } frame(0, out, n); }
static void leave(u8 *out, int code) { out[5] = 0; out[6] = 0; out[7] = code >> 8; out[8] = code; frame(3, out, 4); sc(EXIT, code, 0, 0, 0, 0); for (;;); }
__attribute__((used)) void start(L *sp) {
  int argc = sp[0]; char **argv = (char **)(sp + 1), **env = argv + argc + 1;
  if (argc < 4) sc(EXIT, 2, 0, 0, 0, 0);
  u8 *in = (u8 *)map(2 * 69632), *out = in + 69632; if ((L)in < 0 && (L)in > -4096) sc(EXIT, 125, 0, 0, 0, 0);
  int m = sc(OPENAT, -100, (L)"/dev/ptmx", 02 | 0400 | 02000000, 0, 0), zero = 0, n = 0;
  if (m < 0 || sc(IOCTL, m, 0x40045431, (L)&zero, 0, 0) < 0 || sc(IOCTL, m, 0x80045430, (L)&n, 0, 0) < 0) { say(out, "No terminal could be opened\r\n"); leave(out, 126); }
  size(m, num(argv[1]), num(argv[2]));
  char path[24] = "/dev/pts/", dig[12]; int k = 9, d = 0; unsigned u = n; do dig[d++] = '0' + u % 10; while (u /= 10); while (d) path[k++] = dig[--d]; path[k] = 0;
  L pid = sc(CLONE, 17, 0, 0, 0, 0);
  if (pid < 0) { say(out, "No process could be started\r\n"); leave(out, 126); }
  if (pid == 0) {
    unsigned long none = 0; struct act dfl = {0, 0, 0, 0};
    sc(SIGMASK, 2, (L)&none, 0, 8, 0); for (int s = 1; s < 32; s++) if (s != 9 && s != 19) sc(SIGACTION, s, (L)&dfl, 0, 8, 0);
    sc(SETSID, 0, 0, 0, 0, 0); int t = sc(OPENAT, -100, (L)path, 02, 0, 0); if (t < 0) sc(EXIT, 126, 0, 0, 0, 0);
    sc(IOCTL, t, 0x540E, 0, 0, 0); for (int i = 0; i < 3; i++) if (t != i) sc(DUP3, t, i, 0, 0, 0); for (int i = 3; i < 256; i++) sc(CLOSE, i, 0, 0, 0, 0);
    L e = sc(EXECVE, (L)argv[3], (L)(argv + 3), (L)env, 0, 0); char x[] = "It couldn't start (error 000)\r\n"; e = -e; x[25] = '0' + e / 100 % 10; x[26] = '0' + e / 10 % 10; x[27] = '0' + e % 10; sc(WRITE, 1, (L)x, sizeof x - 1, 0, 0); sc(EXIT, 127, 0, 0, 0, 0);
  }
  int open = 1;
  while (open) {
    struct pfd p[2] = {{0, 1, 0}, {m, 1, 0}}; L r = sc(PPOLL, (L)p, 2, 0, 0, 0); if (r == -4) continue; if (r < 0) break;
    if (p[1].re) { L g = sc(READ, m, (L)(out + 5), 65536, 0, 0); if (g > 0) { if (!frame(0, out, g)) open = 0; } else if (g != -4 && g != -11) break; }
    if (p[0].re) {
      if (!get(0, in, 5)) { open = 0; break; } unsigned len = (unsigned)in[1] << 24 | in[2] << 16 | in[3] << 8 | in[4]; int type = in[0], first = 1;
      while (len > 0) { unsigned part = len > 65536 ? 65536 : len; if (!get(0, in, part)) { open = 0; break; } len -= part;
        if (type == 0) put(m, in, part); else if (type == 1 && part == 4 && first) size(m, in[0] << 8 | in[1], in[2] << 8 | in[3]); first = 0; }
    }
  }
  int st = 0; L got = 0;
  if (!open) { sc(CLOSE, m, 0, 0, 0, 0); sc(KILL, -pid, 1, 0, 0, 0); for (int i = 0; i < 30 && got == 0; i++) { struct ts w = {0, 50000000}; got = sc(WAIT4, pid, (L)&st, 1, 0, 0); if (got == 0) sc(PPOLL, 0, 0, (L)&w, 0, 0); if (i == 20) sc(KILL, pid, 15, 0, 0, 0); } if (got == 0) { sc(KILL, pid, 9, 0, 0, 0); sc(WAIT4, pid, (L)&st, 0, 0, 0); } sc(EXIT, 0, 0, 0, 0, 0); }
  do got = sc(WAIT4, pid, (L)&st, 0, 0, 0); while (got == -4);
  leave(out, st & 127 ? 128 + (st & 127) : st >> 8 & 255);
}
