// Porteiro da Lume: guarda as chaves das IAs (Secrets do Worker) para elas não irem no APK.
// O app assina cada pedido (HMAC com hora e id do celular); o porteiro confere, limita quantos
// pedidos cada celular e cada internet fazem por minuto, coloca a chave e repassa à IA.

const ROUTES = {
  gemini: { base: () => "https://generativelanguage.googleapis.com", key: "GEMINI_API_KEY", google: true },
  groq: { base: () => "https://api.groq.com/openai/v1", key: "GROQ_API_KEY" },
  openrouter: { base: () => "https://openrouter.ai/api/v1", key: "OPENROUTER_API_KEY" },
  nvidia: { base: () => "https://integrate.api.nvidia.com/v1", key: "NVIDIA_API_KEY" },
  mistral: { base: () => "https://api.mistral.ai/v1", key: "MISTRAL_API_KEY" },
  cohere: { base: () => "https://api.cohere.ai/compatibility/v1", key: "COHERE_API_KEY" },
  cloudflare: { base: (env) => `https://api.cloudflare.com/client/v4/accounts/${env.CLOUDFLARE_ACCOUNT_ID}/ai/v1`, key: "CLOUDFLARE_API_TOKEN" },
};

// Só o que a Lume usa: conversar com a IA. Nada de listar, apagar ou gerenciar contas.
const ALLOWED = [
  /^\/chat\/completions$/,
  /^\/v1beta\/models\/[\w.\-]+:(stream)?[gG]enerateContent$/,
  /^\/v1beta\/openai\/chat\/completions$/,
];

const MAX_BODY = 2_000_000; // pergunta + imagem da tela

function fail(status, message, extra = {}) {
  return new Response(JSON.stringify({ error: { message, code: status } }), {
    status,
    headers: { "content-type": "application/json", ...extra },
  });
}

async function hmacHex(secret, text) {
  const key = await crypto.subtle.importKey("raw", new TextEncoder().encode(secret), { name: "HMAC", hash: "SHA-256" }, false, ["sign"]);
  const sig = await crypto.subtle.sign("HMAC", key, new TextEncoder().encode(text));
  return [...new Uint8Array(sig)].map((b) => b.toString(16).padStart(2, "0")).join("");
}

function sameText(a, b) {
  if (a.length !== b.length) return false;
  let d = 0;
  for (let i = 0; i < a.length; i++) d |= a.charCodeAt(i) ^ b.charCodeAt(i);
  return d === 0;
}

export default {
  async fetch(req, env) {
    const url = new URL(req.url);
    if (url.pathname === "/" || url.pathname === "/health") return new Response("Lume ok");

    const m = url.pathname.match(/^\/p\/([a-z]+)(\/.*)?$/);
    const route = m && ROUTES[m[1]];
    if (!route) return fail(404, "Rota desconhecida");
    if (req.method !== "POST") return fail(405, "Só POST");
    const rest = m[2] || "";
    if (!ALLOWED.some((r) => r.test(rest))) return fail(403, "Pedido não permitido");

    // 1) O pedido veio mesmo da Lume? (assinatura com o segredo do app, válida por 5 minutos)
    if (!env.LUME_APP_TOKEN) return fail(500, "Porteiro sem segredo configurado");
    const ts = req.headers.get("X-Lume-Ts") || "";
    const dev = req.headers.get("X-Lume-Device") || "";
    const sig = (req.headers.get("X-Lume-Sig") || "").toLowerCase();
    if (!ts || !dev || !sig || dev.length > 64) return fail(401, "Pedido sem assinatura da Lume");
    if (Math.abs(Date.now() / 1000 - Number(ts)) > 300) return fail(401, "Relógio do celular muito diferente; acerte a hora");
    const expected = await hmacHex(env.LUME_APP_TOKEN, `${ts}\n${url.pathname}\n${dev}`);
    if (!sameText(sig, expected)) return fail(401, "Assinatura inválida");
    if ((env.BLOCKED_DEVICES || "").split(",").map((s) => s.trim()).includes(dev)) return fail(403, "Celular bloqueado");

    // 2) Limite por celular e por internet (evita alguém gastar a cota de todo mundo).
    const ip = req.headers.get("CF-Connecting-IP") || "?";
    if (env.PER_DEVICE && !(await env.PER_DEVICE.limit({ key: dev })).success)
      return fail(429, "Muitos pedidos deste celular: rate limit, try again in 60s", { "retry-after": "60" });
    if (env.PER_IP && !(await env.PER_IP.limit({ key: ip })).success)
      return fail(429, "Muitos pedidos desta internet: rate limit, try again in 60s", { "retry-after": "60" });

    // 3) Coloca a chave verdadeira e repassa.
    const key = env[route.key];
    if (!key) return fail(503, "Essa IA não está configurada no porteiro");
    const len = Number(req.headers.get("content-length") || 0);
    if (len > MAX_BODY) return fail(413, "Pedido grande demais");
    const body = await req.arrayBuffer();
    if (body.byteLength > MAX_BODY) return fail(413, "Pedido grande demais");

    const headers = new Headers({ "content-type": "application/json" });
    if (route.google) {
      headers.set("x-goog-api-key", key);
      // A chave do Google pode ser restrita ao app Lume: repassa a identidade do app.
      for (const h of ["X-Android-Package", "X-Android-Cert"]) { const v = req.headers.get(h); if (v) headers.set(h, v); }
      if (rest.startsWith("/v1beta/openai/")) headers.set("authorization", `Bearer ${key}`);
    } else {
      headers.set("authorization", `Bearer ${key}`);
    }
    if (m[1] === "openrouter") { headers.set("HTTP-Referer", "https://github.com/Luiziano/lume-launcher"); headers.set("X-Title", "Lume"); }

    const upstream = await fetch(route.base(env) + rest + url.search, { method: "POST", headers, body });
    const out = new Headers();
    for (const h of ["content-type", "retry-after", "x-ratelimit-reset-requests", "x-ratelimit-remaining-requests"]) {
      const v = upstream.headers.get(h); if (v) out.set(h, v);
    }
    out.set("cache-control", "no-store");
    return new Response(upstream.body, { status: upstream.status, headers: out });
  },
};
