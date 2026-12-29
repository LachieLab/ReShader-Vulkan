/*
    Pumice - following a mirrored ray through the image

    Needs: viewPosition, gbufferProjection, depthtex1.
*/

// Follows a ray through the scene; returns how surely it hit something, and where on screen.
float traceReflection(vec3 origin, vec3 direction, int steps, float growth, out vec2 hit) {
    float stride = 0.3 + 0.01 * length(origin);
    vec3 position = origin + direction * stride * 0.5;
    vec3 last = origin;
    bool inFront = true;
    hit = vec2(0.0);

    for (int i = 0; i < steps; i++) {
        vec4 clip = gbufferProjection * vec4(position, 1.0);
        if (clip.w <= 0.0) return 0.0;
        vec2 uv = clip.xy / clip.w * 0.5 + 0.5;
        if (uv.x < 0.0 || uv.x > 1.0 || uv.y < 0.0 || uv.y > 1.0) return 0.0;

        float behind = viewPosition(uv, texture2D(depthtex1, uv).r).z - position.z;
        if (behind > 0.0 && (inFront || behind < stride * 1.6 + 0.4)) {
            // Between this step and the last one, close in on where the ray went in.
            vec3 before = last;
            vec3 after = position;
            float gap = behind;
            hit = uv;
            for (int j = 0; j < 6; j++) {
                vec3 middle = (before + after) * 0.5;
                clip = gbufferProjection * vec4(middle, 1.0);
                uv = clip.xy / clip.w * 0.5 + 0.5;
                float depth = viewPosition(uv, texture2D(depthtex1, uv).r).z - middle.z;
                if (depth > 0.0) {
                    after = middle;
                    gap = depth;
                    hit = uv;
                } else {
                    before = middle;
                }
            }
            // A ray that only passed behind something nearer is still far behind it here, and goes on.
            if (gap < 0.4 + 0.02 * length(after)) {
                // Reflections fade towards the screen's edges, where there is nothing left to show.
                vec2 border = smoothstep(vec2(0.0), vec2(0.12), hit) * (1.0 - smoothstep(vec2(0.88), vec2(1.0), hit));
                return border.x * border.y;
            }
        }
        inFront = behind <= 0.0;
        last = position;
        stride *= growth;
        position += direction * stride;
    }
    return 0.0;
}
