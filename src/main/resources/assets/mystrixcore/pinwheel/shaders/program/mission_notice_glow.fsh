#version 150

uniform float VeilRenderTime;

in vec4 vertexColor;
in vec2 localPos;

out vec4 fragColor;

void main() {
    float shimmer = 0.55 + 0.45 * sin(VeilRenderTime * 7.0 + localPos.x * 0.055);
    float pulse = 0.82 + 0.18 * sin(VeilRenderTime * 3.2);
    float intensity = (0.55 + 0.45 * shimmer) * pulse;
    vec3 color = vertexColor.rgb * (0.90 + 0.28 * shimmer);
    fragColor = vec4(color, vertexColor.a * intensity);
}
