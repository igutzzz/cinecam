#version 300 es
#extension GL_OES_EGL_image_external_essl3 : require
precision mediump float;
uniform samplerExternalOES uCam;
uniform mediump sampler3D uLut;
uniform int uPlain;        // 1: raw camera colour only (histogram pass)
uniform int uMonitorLut;
uniform float uZebra;      // threshold 0..1, or > 1 to disable
uniform int uPeaking;
uniform vec2 uTexel;
in vec2 vTex;
out vec4 o;

float luma(vec3 c) { return dot(c, vec3(0.2126, 0.7152, 0.0722)); }
float l(vec2 d) { return luma(texture(uCam, vTex + d * uTexel).rgb); }

void main() {
    // The camera colour is the recorded signal (same ISP tone curve as the file).
    vec3 c = texture(uCam, vTex).rgb;
    if (uPlain == 1) { o = vec4(c, 1.0); return; }

    // Monitoring LUT changes only what is shown.
    vec3 shown = uMonitorLut == 1 ? texture(uLut, c * (32.0 / 33.0) + 0.5 / 33.0).rgb : c;

    // Zebra and peaking are judged on the recorded signal, not on the LUT view.
    if (luma(c) >= uZebra && mod(gl_FragCoord.x + gl_FragCoord.y, 16.0) < 8.0) shown = vec3(0.0);
    if (uPeaking == 1) {
        float gx = -l(vec2(-1, -1)) - 2.0 * l(vec2(-1, 0)) - l(vec2(-1, 1)) + l(vec2(1, -1)) + 2.0 * l(vec2(1, 0)) + l(vec2(1, 1));
        float gy = -l(vec2(-1, -1)) - 2.0 * l(vec2(0, -1)) - l(vec2(1, -1)) + l(vec2(-1, 1)) + 2.0 * l(vec2(0, 1)) + l(vec2(1, 1));
        if (length(vec2(gx, gy)) > 0.25) shown = vec3(1.0, 0.0, 0.0);
    }
    o = vec4(shown, 1.0);
}
