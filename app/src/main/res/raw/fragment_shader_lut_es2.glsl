#version 100
precision highp float;
varying vec2 vTexSamplingCoord;
uniform sampler2D uTexSampler;
uniform sampler2D uLutSampler;
uniform float uLutSize;
uniform vec3 uDomainMin;
uniform vec3 uDomainMax;

vec3 linearToSrgb(vec3 c) {
    vec3 low = c * 12.92;
    vec3 high = 1.055 * pow(max(c, vec3(0.0)), vec3(1.0 / 2.4)) - 0.055;
    return mix(low, high, step(vec3(0.0031308), c));
}

vec3 srgbToLinear(vec3 c) {
    vec3 low = c / 12.92;
    vec3 high = pow(max((c + 0.055) / 1.055, vec3(0.0)), vec3(2.4));
    return mix(low, high, step(vec3(0.04045), c));
}

vec3 sampleSlice(vec3 color, float blueSlice) {
    float x = (blueSlice * uLutSize + color.r * (uLutSize - 1.0) + 0.5) /
              (uLutSize * uLutSize);
    float y = (color.g * (uLutSize - 1.0) + 0.5) / uLutSize;
    return texture2D(uLutSampler, vec2(x, y)).rgb;
}

void main() {
    vec4 source = texture2D(uTexSampler, vTexSamplingCoord);
    // Media3 supplies linear BT.709 pixels; the .cube files use display-referred sRGB.
    vec3 srgb = linearToSrgb(source.rgb);
    vec3 color = clamp((srgb - uDomainMin) / max(uDomainMax - uDomainMin, vec3(0.000001)), 0.0, 1.0);
    float blue = color.b * (uLutSize - 1.0);
    float lowSlice = floor(blue);
    float highSlice = min(lowSlice + 1.0, uLutSize - 1.0);
    vec3 lowColor = sampleSlice(color, lowSlice);
    vec3 highColor = sampleSlice(color, highSlice);
    vec3 graded = mix(lowColor, highColor, fract(blue));
    gl_FragColor = vec4(srgbToLinear(graded), source.a);
}
