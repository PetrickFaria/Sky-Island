#version 150

uniform sampler2D Sampler0;
in vec4 vertexColor;
in vec2 texCoord0;
out vec4 fragColor;

void main() {
    vec4 texel = texture(Sampler0, texCoord0) * vertexColor;
    if (texel.a < 0.1) discard;
    float gray = dot(texel.rgb, vec3(0.2126, 0.7152, 0.0722));
    fragColor = vec4(vec3(gray), texel.a);
}
