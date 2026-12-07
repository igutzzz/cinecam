#version 300 es
in vec2 aPos;
in vec2 aTex;
uniform mat4 uTexMatrix;
uniform mat2 uRot;   // undoes the display rotation (landscape-locked activity, camera buffers tagged for portrait)
out vec2 vTex;
void main() {
    vec2 t = uRot * (aTex - 0.5) + 0.5;
    vTex = (uTexMatrix * vec4(t, 0.0, 1.0)).xy;
    gl_Position = vec4(aPos, 0.0, 1.0);
}
