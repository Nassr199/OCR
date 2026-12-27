/* For tools/oldfilms.sh: what Xvid's own encoder gives, one chunk for each frame that goes into it, as its driver gave them to the
 * programs that wrote the old AVI files. xvid_chunks W H max_b packed drop quarter_pel gmc < yuv420p > size, key, bytes… (size -1: none came out)
 */
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <xvid.h>
int main(int c, char **v) {
    if (c < 8) return 1;
    int w = atoi(v[1]), h = atoi(v[2]), q = atoi(v[6]), gmc = atoi(v[7]);
    xvid_gbl_init_t g; memset(&g, 0, sizeof g); g.version = XVID_VERSION; xvid_global(NULL, XVID_GBL_INIT, &g, NULL);
    xvid_enc_create_t e; memset(&e, 0, sizeof e);
    e.version = XVID_VERSION; e.width = w; e.height = h; e.fincr = 1001; e.fbase = 24000; e.max_key_interval = 60;
    e.max_bframes = atoi(v[3]); e.bquant_ratio = 150; e.bquant_offset = 100; e.frame_drop_ratio = atoi(v[5]);
    e.global = atoi(v[4]) ? XVID_GLOBAL_PACKED : 0;
    if (xvid_encore(NULL, XVID_ENC_CREATE, &e, NULL) < 0) return 2;
    int n = w * h * 3 / 2, end = 0, none = -1;
    unsigned char *in = malloc((size_t) n), *out = malloc((size_t) n * 2);
    for (;;) {
        if (!end && fread(in, 1, (size_t) n, stdin) != (size_t) n) end = 1;
        xvid_enc_frame_t f; memset(&f, 0, sizeof f);
        f.version = XVID_VERSION; f.bitstream = out; f.length = n * 2;
        if (end) f.input.csp = XVID_CSP_NULL;
        else {
            f.input.csp = XVID_CSP_PLANAR;
            f.input.plane[0] = in; f.input.plane[1] = in + w * h; f.input.plane[2] = in + w * h * 5 / 4;
            f.input.stride[0] = w; f.input.stride[1] = f.input.stride[2] = w / 2;
        }
        f.vol_flags = (q ? XVID_VOL_QUARTERPEL : 0) | (gmc ? XVID_VOL_GMC : 0);
        f.vop_flags = XVID_VOP_HALFPEL | XVID_VOP_HQACPRED;
        f.motion = XVID_ME_ADVANCEDDIAMOND16 | XVID_ME_HALFPELREFINE16 | (q ? XVID_ME_QUARTERPELREFINE16 : 0) | (gmc ? XVID_ME_GME_REFINE : 0);
        f.type = XVID_TYPE_AUTO; f.quant = 4;
        int r = xvid_encore(e.handle, XVID_ENC_ENCODE, &f, NULL), key = (f.out_flags & XVID_KEYFRAME) != 0;
        if (r <= 0) {
            if (end) return r < 0 && r != XVID_ERR_END ? 3 : 0;
            if (r < 0) return 3;
            fwrite(&none, 4, 1, stdout); fwrite(&key, 4, 1, stdout);
            continue;
        }
        fwrite(&r, 4, 1, stdout); fwrite(&key, 4, 1, stdout); fwrite(out, 1, (size_t) r, stdout);
    }
}
