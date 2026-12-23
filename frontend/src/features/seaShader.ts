// Adapted from the author’s mountShader component. Stop after the introductory movement.
const vertexSource = `#version 300 es
void main() {
  vec2 p = vec2(float((gl_VertexID << 1) & 2), float(gl_VertexID & 2));
  gl_Position = vec4(p * 2.0 - 1.0, 0.0, 1.0);
}`;

const fragmentSource = `#version 300 es
precision highp float;
uniform vec2 resolution;
uniform float phase;
out vec4 pixel;

void main() {
  vec2 uv = gl_FragCoord.xy / resolution;
  vec2 p = uv - 0.5;
  p.x *= resolution.x / resolution.y;
  vec2 center = vec2(-0.3 + 0.24 * cos(phase), 0.2 * sin(phase));
  float glow = exp(-2.6 * dot(p - center, p - center));
  float waves = 0.5 + 0.5 * sin(10.0 * p.y + 2.5 * sin(p.x * 2.0 + phase));
  vec3 color = mix(vec3(0.035, 0.075, 0.14), vec3(0.05, 0.39, 0.36),
    glow * (0.56 + 0.24 * waves));
  pixel = vec4(color, 1.0);
}`;

function createProgram(gl: WebGL2RenderingContext) {
  const program = gl.createProgram();
  if (!program) return null;
  for (const [type, source] of [
    [gl.VERTEX_SHADER, vertexSource],
    [gl.FRAGMENT_SHADER, fragmentSource],
  ] as const) {
    const shader = gl.createShader(type);
    if (!shader) {
      gl.deleteProgram(program);
      return null;
    }
    gl.shaderSource(shader, source);
    gl.compileShader(shader);
    if (!gl.getShaderParameter(shader, gl.COMPILE_STATUS)) {
      gl.deleteShader(shader);
      gl.deleteProgram(program);
      return null;
    }
    gl.attachShader(program, shader);
    gl.deleteShader(shader);
  }
  gl.linkProgram(program);
  if (gl.getProgramParameter(program, gl.LINK_STATUS)) return program;
  gl.deleteProgram(program);
  return null;
}

/** Start a decorative WebGL background and return a cleanup function. */
export function mountShader(canvas: HTMLCanvasElement) {
  const gl = canvas.getContext("webgl2", { alpha: false, preserveDrawingBuffer: true, antialias: false });
  const program = gl && createProgram(gl);
  if (!gl || !program) return () => {};

  const resolution = gl.getUniformLocation(program, "resolution");
  const phase = gl.getUniformLocation(program, "phase");
  const maxViewport = gl.getParameter(gl.MAX_VIEWPORT_DIMS);
  const reducedMotion = window.matchMedia("(prefers-reduced-motion: reduce)");
  let visible = false;
  let stopped = false;
  let frame = 0;
  const start = performance.now();

  const draw = (time: number) => {
    const ratio = Math.min(window.devicePixelRatio || 1, 1.5);
    const width = Math.min(maxViewport[0], Math.max(1, Math.round(canvas.clientWidth * ratio)));
    const height = Math.min(maxViewport[1], Math.max(1, Math.round(canvas.clientHeight * ratio)));
    if (canvas.width !== width) canvas.width = width;
    if (canvas.height !== height) canvas.height = height;
    gl.viewport(0, 0, width, height);
    gl.useProgram(program);
    gl.uniform2f(resolution, width, height);
    gl.uniform1f(phase, (time % 12000) / 12000 * 2 * Math.PI);
    gl.drawArrays(gl.TRIANGLES, 0, 3);
    if (!canvas.hasAttribute("data-rendered")) canvas.setAttribute("data-rendered", "");
  };

  function animate(time: number) {
    const elapsed = time - start;
    draw(Math.min(4200, elapsed));
    if (elapsed < 4200) frame = requestAnimationFrame(animate);
  }

  function update() {
    cancelAnimationFrame(frame);
    if (stopped || !visible || document.hidden) return;
    if (reducedMotion.matches) {
      draw(0);
    } else {
      frame = requestAnimationFrame(animate);
    }
  }

  const visibility = new IntersectionObserver(([entry]) => {
    visible = entry.isIntersecting;
    update();
  });
  const resize = new ResizeObserver(update);

  const dispose = () => {
    if (stopped) return;
    stopped = true;
    cancelAnimationFrame(frame);
    visibility.disconnect();
    resize.disconnect();
    reducedMotion.removeEventListener("change", update);
    document.removeEventListener("visibilitychange", update);
    canvas.removeEventListener("webglcontextlost", dispose);
    canvas.removeAttribute("data-rendered");
    gl.deleteProgram(program);
  };

  canvas.addEventListener("webglcontextlost", dispose);
  document.addEventListener("visibilitychange", update);
  reducedMotion.addEventListener("change", update);
  visibility.observe(canvas);
  resize.observe(canvas);
  return dispose;
}
