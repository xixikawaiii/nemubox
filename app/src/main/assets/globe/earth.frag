#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif
uniform sampler2D atlas;
uniform vec2 viewport;
uniform float radius;
uniform vec3 pose;
const float PI = 3.14159265;
void main() {
    vec2 p = (gl_FragCoord.xy - .5 * viewport) / radius;
    float r = length(p);
    float edge = (r - 1.) * radius;
    float moon = clamp(.44 + dot(p, vec2(-.32,.48)), .0, 1.);
    vec3 sky = mix(vec3(.055,.092,.158), vec3(.37,.53,.73), moon);
    float atmosphere = exp(-max(0.,r-1.)*42.);
    if (r >= 1.) {
        float alpha = (.36 + .23*moon) * atmosphere;
        gl_FragColor = vec4(sky * alpha, alpha);
        return;
    }
    float z = sqrt(max(0., 1. - dot(p,p)));
    float lat = asin(clamp(p.y*pose.y + z*pose.x,-1.,1.));
    float lon = atan(p.x, z*pose.y - p.y*pose.x) + pose.z;
    vec2 uv = vec2(fract(.5 + lon/(2.*PI)), .5 - lat/PI);
    vec3 radiance = texture2D(atlas, uv).rgb;
    // The original equirectangular map carries the actual radiance pattern.
    float warmth = smoothstep(.13,.68,radiance.r);
    vec3 surface = radiance * vec3(.85,.91,1.06) + vec3(.008,.014,.025);
    surface += warmth * vec3(.26,.105,.012);
    surface *= .62 + .38 * smoothstep(.0,.78,z);
    float rim = pow(1. - z, 3.0);
    vec3 color = surface + sky * (.036 + .55 * rim);
    gl_FragColor = vec4(mix(color, sky*.58, smoothstep(-1.4,0.,edge)), 1.);
}
