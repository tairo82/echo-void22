#version 150

uniform sampler2D DiffuseSampler;
uniform sampler2D DepthSampler;
uniform vec2 OutSize;
uniform float Clock;
uniform float Blur;
uniform float Dof;
uniform float Focus;
uniform float Far;
uniform float Vignette;
uniform float Saturation;
uniform float Contrast;
uniform float Brightness;
uniform float TintR;
uniform float TintG;
uniform float TintB;
uniform float Distort;
uniform float Chromatic;
uniform float SkyOnly;

in vec2 texCoord;
out vec4 fragColor;

float hash(vec2 p) {
    return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453);
}

float noise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash(i), hash(i + vec2(1.0, 0.0)), f.x), mix(hash(i + vec2(0.0, 1.0)), hash(i + vec2(1.0, 1.0)), f.x), f.y);
}

float distanceAt(vec2 uv) {
    float near = 0.05;
    float z = texture(DepthSampler, uv).r * 2.0 - 1.0;
    return 2.0 * near * Far / (Far + near - z * (Far - near));
}

float skyAt(vec2 uv) {
    return step(0.99999, texture(DepthSampler, uv).r);
}

vec3 sampleBlurred(vec2 uv, float radius) {
    if (radius < 0.5) {
        return texture(DiffuseSampler, uv).rgb;
    }
    vec3 sum = texture(DiffuseSampler, uv).rgb;
    float total = 1.0;
    // 24 точки по спирали: ровный кружок без видимой решётки.
    for (int i = 1; i <= 24; i++) {
        float a = float(i) * 2.39996;
        float r = sqrt(float(i) / 24.0) * radius;
        sum += texture(DiffuseSampler, clamp(uv + vec2(cos(a), sin(a)) * r / OutSize, vec2(0.001), vec2(0.999))).rgb;
        total += 1.0;
    }
    return sum / total;
}

void main() {
    vec2 uv = texCoord;
    float mask = SkyOnly > 0.5 ? skyAt(uv) : 1.0;

    if (Distort > 0.001) {
        vec2 q = uv * vec2(OutSize.x / OutSize.y, 1.0) * 3.5;
        vec2 warp = vec2(noise(q + vec2(Clock * 0.45, Clock * 0.2)), noise(q + vec2(41.0 - Clock * 0.3, Clock * 0.35))) - 0.5;
        warp += 0.4 * (vec2(noise(q * 2.7 - Clock * 0.6), noise(q * 2.7 + 17.0 + Clock * 0.5)) - 0.5);
        vec2 moved = clamp(uv + warp * 0.13 * Distort * mask, vec2(0.001), vec2(0.999));
        // Искажая небо, не затягиваем в него силуэты переднего плана.
        if (SkyOnly < 0.5 || skyAt(moved) > 0.5) {
            uv = moved;
        }
    }

    float scale = OutSize.y / 1080.0;
    float radius = Blur * 22.0;
    if (Dof > 0.001) {
        float d = distanceAt(uv);
        radius = max(radius, Dof * 16.0 * smoothstep(0.12, 1.0, abs(d - Focus) / max(d, 0.1)));
    }

    vec3 color = sampleBlurred(uv, radius * scale);
    if (Chromatic > 0.001) {
        vec2 shift = (uv - 0.5) * 0.014 * Chromatic * mask;
        color.r = mix(color.r, sampleBlurred(uv + shift, radius * scale).r, mask);
        color.b = mix(color.b, sampleBlurred(uv - shift, radius * scale).b, mask);
    }

    if (SkyOnly > 0.5 && Distort > 0.001) { // ночное небо почти однотонно, поэтому искажение подсвечено волнами энергии
        vec2 q = uv * vec2(OutSize.x / OutSize.y, 1.0);
        float swirl = noise(q * 2.2 + vec2(noise(q * 1.7 + Clock * 0.15), Clock * 0.08) * 2.5);
        float band = pow(1.0 - abs(noise(q * 3.0 + swirl * 2.0 - Clock * 0.12) * 2.0 - 1.0), 6.0);
        color += mix(vec3(0.42, 0.20, 0.85), vec3(0.10, 0.75, 0.85), swirl) * band * 0.6 * Distort * mask;
    }

    color *= Brightness * vec3(TintR, TintG, TintB);
    float luma = dot(color, vec3(0.2126, 0.7152, 0.0722));
    color = mix(vec3(luma), color, Saturation);
    color = (color - 0.5) * Contrast + 0.5;

    vec2 c = texCoord - 0.5;
    color *= 1.0 - Vignette * smoothstep(0.25, 0.78, length(c * vec2(1.0, 0.85)) * 1.15);
    // Лёгкий шум скрывает ступеньки на тёмных градиентах.
    color += (hash(gl_FragCoord.xy) - 0.5) / 255.0;
    fragColor = vec4(clamp(color, 0.0, 1.0), 1.0);
}
