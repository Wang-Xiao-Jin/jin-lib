#version 150
// Surface response, optical paths and beam intersections adapted from
// Wang-Xiao-Jin/jin-netease-lib, resources/jin_depth_light.fragment (MIT).
uniform sampler2D sceneColor;
uniform sampler2D sceneDepth;
uniform mat4 inverseViewProjection;
uniform bool zeroToOne;
uniform int lightCount;
uniform vec4 data[48];
in vec2 uv;
out vec4 pixel;

float radialIntegral(float offset, float chordSquared) {
    float square = offset * offset;
    return offset * (chordSquared * chordSquared + square * (0.2 * square - (2.0 / 3.0) * chordSquared));
}

float lightPath(vec4 source, vec3 ray, float surfaceDistance) {
    vec3 center = source.xyz / source.w;
    float along = dot(center, ray);
    vec3 perpendicular = center - along * ray;
    float chordSquared = 1.0 - dot(perpendicular, perpendicular);
    if (chordSquared <= 0.0) return 0.0;
    float halfChord = sqrt(chordSquared);
    float start = max(-halfChord, -along);
    float end = halfChord;
    if (surfaceDistance > 0.0) end = min(end, surfaceDistance / source.w - along);
    if (end <= start) return 0.0;
    return 0.9375 * max(0.0, radialIntegral(end, chordSquared) - radialIntegral(start, chordSquared));
}

vec3 surfaceResponse(vec3 color) {
    float peak = max(color.r, max(color.g, color.b));
    vec3 reflectance = clamp(color / (0.14 + 0.72 * peak), 0.0, 1.0);
    return mix(vec3(0.08), vec3(1.0), reflectance);
}

float radialFalloff(float fraction) {
    float segment = fraction * 5.0;
    if (segment < 1.0) return 1.0 + segment * segment * (-0.45 + 0.20 * segment);
    if (segment < 2.0) {
        segment -= 1.0;
        return 0.75 + segment * (-0.30 + segment * (-0.15 + 0.10 * segment));
    }
    if (segment < 3.0) {
        segment -= 2.0;
        return 0.40 + segment * (-0.30 + segment * (0.04 + 0.02 * segment));
    }
    return (1.0 - fraction) * (1.0 - fraction);
}

vec3 contribution(vec4 source, float tint, float volume, vec3 response, vec3 point,
                        vec3 normal, vec3 ray, float surfaceDistance) {
    if (source.w <= 0.0) return vec3(0.0);
    float intensity = floor(tint / 262144.0) / 63.0;
    vec3 rgb = mod(floor(tint / vec3(4096.0, 64.0, 1.0)), 64.0) / 63.0;
    vec3 scatter = vec3(0.0);
    if (volume > 0.0) {
        float path = lightPath(source, ray, surfaceDistance);
        scatter = rgb * (1.0 - exp(-volume * intensity * path));
    }
    float radius = source.w;
    vec3 delta = source.xyz - point;
    float squared = dot(delta, delta);
    if (surfaceDistance <= 0.0 || squared >= radius * radius) return scatter;
    float distanceToLight = sqrt(squared);
    float facing = dot(normal, normal) > 0.0 ? dot(delta, normal) / max(distanceToLight, 0.001) : 1.0;
    float nearLight = 1.0 - smoothstep(1.0, max(1.01, radius), distanceToLight);
    float diffuse = mix(clamp(0.65 + facing * 0.35, 0.0, 1.0), 1.0, nearLight);
    float gain = intensity * diffuse * radialFalloff(distanceToLight / radius);
    vec3 surface = response * mix(rgb, vec3(1.0), 0.42 * nearLight) * gain;
    return surface + (1.0 - surface) * scatter;
}

float beamMask(vec3 offset, vec3 axis, float reach,
                     float startRadius, float endRadius, float inner) {
    float along = dot(offset, axis);
    if (along < 0.0 || along >= reach) return 0.0;
    float fraction = along / reach;
    float radius = mix(startRadius, endRadius, fraction);
    float edge = length(offset - axis * along) / max(radius, 0.00001);
    float mask = 1.0 - smoothstep(min(inner, 0.9999), 1.0, edge);
    return mask * (startRadius > 0.0 ? 1.0 : radialFalloff(fraction));
}

vec2 beamInterval(vec3 origin, vec3 axis, float reach,
                        float startRadius, float endRadius, vec3 ray, float depth) {
    float cosine = dot(axis, ray);
    float base = dot(axis, origin);
    float last = length(origin) + reach + endRadius;
    float lower = 0.0;
    float upper = depth > 0.0 ? min(last, depth) : last;
    if (abs(cosine) > 0.000001) {
        vec2 caps = vec2(base, base + reach) / cosine;
        lower = max(lower, min(caps.x, caps.y));
        upper = min(upper, max(caps.x, caps.y));
    } else if (base > 0.0 || base < -reach) return vec2(0.0);
    if (upper <= lower) return vec2(0.0);
    float slope = (endRadius - startRadius) / reach;
    vec3 tangent = ray - cosine * axis;
    float shift = clamp(dot(origin, ray), lower, upper);
    float axial = shift * cosine - base;
    vec3 delta = ray * shift - origin - axis * axial;
    float radius = startRadius + slope * axial;
    float rate = cosine * slope;
    float quad = dot(tangent, tangent) - rate * rate;
    float linear = dot(delta, tangent) - radius * rate;
    float bias = dot(delta, delta) - radius * radius;
    float disc = linear * linear - quad * bias;
    if (abs(quad) < 0.0000001) {
        if (abs(linear) < 0.0000001) {
            if (bias > 0.0) return vec2(0.0);
        } else {
            float boundary = shift - bias / (2.0 * linear);
            if (linear > 0.0) upper = min(upper, boundary);
            else lower = max(lower, boundary);
        }
    } else if (disc > 0.0) {
        float center = shift - linear / quad;
        float halfSpan = sqrt(disc) / abs(quad);
        if (quad > 0.0) {
            lower = max(lower, center - halfSpan);
            upper = min(upper, center + halfSpan);
        } else if (cosine > 0.0) lower = max(lower, center + halfSpan);
        else upper = min(upper, center - halfSpan);
    } else if (quad > 0.0) return vec2(0.0);
    return vec2(lower, upper);
}

vec3 beamContribution(vec4 source, vec4 direction, vec4 params,
                            vec3 response, vec3 point, vec3 normal, vec3 ray, float depth) {
    float reach = -source.w;
    float surface = depth > 0.0 ? beamMask(point - source.xyz, direction.xyz, reach, direction.w, params.w, params.y) : 0.0;
    float path = 0.0;
    if (params.z > 0.0) {
        vec2 span = beamInterval(source.xyz, direction.xyz, reach, direction.w, params.w, ray, depth);
        if (span.y > span.x) {
            vec3 mid = ray * (0.5 * (span.x + span.y)) - source.xyz;
            vec3 stepRay = ray * (0.387298335 * (span.y - span.x));
            float radius = mix(direction.w, params.w, clamp(dot(mid, direction.xyz) / reach, 0.0, 1.0));
            path = 8.0 * beamMask(mid, direction.xyz, reach, direction.w, params.w, params.y);
            path += 5.0 * beamMask(mid - stepRay, direction.xyz, reach, direction.w, params.w, params.y);
            path += 5.0 * beamMask(mid + stepRay, direction.xyz, reach, direction.w, params.w, params.y);
            path *= (span.y - span.x) / max(36.0 * radius, 0.0001);
        }
    }
    float intensity = floor(params.x / 262144.0) / 63.0;
    vec3 rgb = mod(floor(params.x / vec3(4096.0, 64.0, 1.0)), 64.0) / 63.0;
    vec3 scatter = rgb * (1.0 - exp(-params.z * intensity * path));
    return scatter + (1.0 - scatter) * response * rgb * (intensity * surface);
}


vec3 cellCenter(vec3 offset, float density, bool smoothEdges) {
    vec3 scaled = offset * density;
    if (!smoothEdges) return (floor(scaled + 0.0001) + 0.5) / density;
    vec3 nearest = floor(scaled + 0.5);
    vec3 edge = smoothstep(vec3(-0.18), vec3(0.18), scaled - nearest);
    return (nearest + edge - 0.5) / density;
}

void sampleGrid(inout vec3 origin, inout float volume, inout vec3 point,
                float span, vec3 normal) {
    float flags = floor(volume / 262144.0);
    float pixels = exp2(floor(flags / 8.0));
    float density = mod(flags, 8.0) >= 4.0 ? pixels / max(span, 0.00001) : pixels;
    bool smoothEdges = mod(flags, 2.0) > 0.5;
    vec3 phase = mod(floor(volume / vec3(256.0, 16.0, 1.0)), 16.0);
    vec3 anchor = origin;
    origin += phase / (16.0 * density);
    volume = mod(floor(volume / 4096.0), 64.0) / 31.5;
    volume *= volume;
    vec3 snapped = anchor + cellCenter(point - anchor, density, smoothEdges);
    point = snapped - normal * dot(snapped - point, normal);
}

void main() {
    vec4 color = texture(sceneColor, uv);
    float depth = texture(sceneDepth, uv).r;
    float z = depth < 1.0 ? depth : 0.5;
    vec4 world = inverseViewProjection * vec4(uv * 2.0 - 1.0, zeroToOne ? z : z * 2.0 - 1.0, 1.0);
    vec3 point = world.xyz / world.w;
    float distanceFromEye = max(length(point), 0.00001);
    vec3 ray = point / distanceFromEye;
    float surfaceDistance = depth < 1.0 ? distanceFromEye : 0.0;
    vec3 plane = cross(dFdx(point), dFdy(point));
    vec3 normal = plane * inversesqrt(max(dot(plane, plane), 1e-12));
    if (dot(point, normal) > 0.0) normal = -normal;
    vec3 response = surfaceResponse(color.rgb);
    vec3 remaining = vec3(1.0);
    for (int i = 0; i < lightCount; i++) {
        vec4 source = data[3*i];
        vec4 params = data[3*i+2];
        vec3 samplePoint = point;
        if (params.z >= 262144.0) {
            float span = source.w > 0.0 ? 2.0 * source.w : (data[3*i+1].w > 0.0 ? -source.w : 2.0 * params.w);
            sampleGrid(source.xyz, params.z, samplePoint, span, normal);
        }
        vec3 tint;
        if (source.w < 0.0) {
            tint = beamContribution(source, data[3*i+1], params, response, samplePoint, normal, ray, surfaceDistance);
        } else {
            tint = contribution(source, params.x, params.z, response, samplePoint, normal, ray, surfaceDistance);
        }
        remaining *= 1.0 - tint;
    }
    pixel = vec4(color.rgb + (1.0 - color.rgb) * (1.0 - remaining), color.a);
}
