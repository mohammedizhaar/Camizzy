#version 100
precision highp float;
varying vec2 vTexSamplingCoord;
uniform sampler2D uTexSampler;
uniform sampler2D uLutSampler;
uniform float uLutSize;

vec3 sampleSlice(vec3 color, float blueSlice) {
    float x = (blueSlice * uLutSize + color.r * (uLutSize - 1.0) + 0.5) /
              (uLutSize * uLutSize);
    float y = (color.g * (uLutSize - 1.0) + 0.5) / uLutSize;
    return texture2D(uLutSampler, vec2(x, y)).rgb;
}

void main() {
    vec4 source = texture2D(uTexSampler, vTexSamplingCoord);
    vec3 color = clamp(source.rgb, 0.0, 1.0);
    float blue = color.b * (uLutSize - 1.0);
    float lowSlice = floor(blue);
    float highSlice = min(lowSlice + 1.0, uLutSize - 1.0);
    vec3 lowColor = sampleSlice(color, lowSlice);
    vec3 highColor = sampleSlice(color, highSlice);
    gl_FragColor = vec4(mix(lowColor, highColor, fract(blue)), source.a);
}
