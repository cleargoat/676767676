#version 150

uniform sampler2D DiffuseSampler;
uniform vec2 OutSize;
uniform float Time;

in vec2 texCoord;
out vec4 fragColor;

float rand(vec2 co) {
    return fract(sin(dot(co, vec2(12.9898, 78.233))) * 43758.5453);
}

void main() {
    vec2 uv = texCoord;

    // Banda de "tracking" que sube por la pantalla
    float bandPos = fract(1.0 - Time);
    float band = smoothstep(0.05, 0.0, abs(uv.y - bandPos));
    uv.x += band * 0.03 * (rand(vec2(Time, floor(uv.y * 80.0))) - 0.3);

    // Jitter horizontal por linea
    float line = floor(uv.y * OutSize.y * 0.5);
    uv.x += (rand(vec2(line, floor(Time * 24.0))) - 0.5) * 0.0025;

    // Aberracion cromatica
    float off = 0.003 + band * 0.01;
    float r = texture(DiffuseSampler, uv + vec2(off, 0.0)).r;
    float g = texture(DiffuseSampler, uv).g;
    float b = texture(DiffuseSampler, uv - vec2(off, 0.0)).b;
    vec3 col = vec3(r, g, b);

    // Desaturado + tinte calido de cinta
    float lum = dot(col, vec3(0.299, 0.587, 0.114));
    col = mix(vec3(lum), col, 0.75);
    col *= vec3(1.05, 1.0, 0.92);

    // Scanlines
    col *= 0.94 + 0.06 * sin(uv.y * OutSize.y * 3.14159);

    // Ruido
    col += (rand(uv * OutSize + Time) - 0.5) * 0.10;
    col += band * 0.08;

    // Vineta
    vec2 d = texCoord - 0.5;
    col *= 1.0 - dot(d, d) * 0.9;

    fragColor = vec4(clamp(col, 0.0, 1.0), 1.0);
}
