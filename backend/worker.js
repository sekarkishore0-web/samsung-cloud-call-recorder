const JSON_HEADERS = { "content-type": "application/json; charset=utf-8" };

function json(data, status = 200) {
  return new Response(JSON.stringify(data), { status, headers: JSON_HEADERS });
}

function corsHeaders(request, env) {
  const origin = request.headers.get("Origin") || "";
  const allowed = (env.ALLOWED_ORIGIN || "").split(",").map(v => v.trim()).filter(Boolean);
  const headers = new Headers({
    "Access-Control-Allow-Methods": "POST, OPTIONS, GET",
    "Access-Control-Allow-Headers": "Authorization, Content-Type",
    "Vary": "Origin"
  });
  if (allowed.includes(origin)) headers.set("Access-Control-Allow-Origin", origin);
  return headers;
}

function constantTimeEqual(a, b) {
  if (typeof a !== "string" || typeof b !== "string" || a.length !== b.length) return false;
  let diff = 0;
  for (let i = 0; i < a.length; i++) diff |= a.charCodeAt(i) ^ b.charCodeAt(i);
  return diff === 0;
}

async function hmac(secret, message) {
  const key = await crypto.subtle.importKey(
    "raw", new TextEncoder().encode(secret), { name: "HMAC", hash: "SHA-256" }, false, ["sign"]
  );
  const signature = await crypto.subtle.sign("HMAC", key, new TextEncoder().encode(message));
  return btoa(String.fromCharCode(...new Uint8Array(signature)))
    .replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/g, "");
}

async function notifyByEmail(env, objectKey, filename, size) {
  if (!env.RESEND_API_KEY || !env.NOTIFICATION_EMAIL || !env.PUBLIC_BASE_URL || !env.DOWNLOAD_SECRET) {
    throw new Error("Email and secure-link environment variables are not configured.");
  }

  const expires = Math.floor(Date.now() / 1000) + 60 * 60 * 24;
  const signature = await hmac(env.DOWNLOAD_SECRET, objectKey + ":" + expires);
  const link = new URL("/api/recordings/download", env.PUBLIC_BASE_URL);
  link.searchParams.set("key", objectKey);
  link.searchParams.set("expires", String(expires));
  link.searchParams.set("signature", signature);

  const response = await fetch("https://api.resend.com/emails", {
    method: "POST",
    headers: {
      "Authorization": "Bearer " + env.RESEND_API_KEY,
      "Content-Type": "application/json"
    },
    body: JSON.stringify({
      from: env.EMAIL_FROM || "Call Recording Backup <onboarding@resend.dev>",
      to: [env.NOTIFICATION_EMAIL],
      subject: "New call recording backup uploaded",
      text: "A recording was uploaded.\n\nFile: " + filename +
        "\nSize: " + size + " bytes\n\nSecure download link (expires in 24 hours):\n" + link.toString() +
        "\n\nOnly open this link if you are authorized to access this recording."
    })
  });

  if (!response.ok) throw new Error("Email provider rejected the notification.");
}

export default {
  async fetch(request, env) {
    const cors = corsHeaders(request, env);
    if (request.method === "OPTIONS") return new Response(null, { status: 204, headers: cors });

    const url = new URL(request.url);
    try {
      if (url.pathname === "/health" && request.method === "GET") {
        return json({ ok: true, service: "call-recording-backup-api" });
      }

      if (url.pathname === "/api/recordings" && request.method === "POST") {
        const auth = request.headers.get("Authorization") || "";
        const supplied = auth.startsWith("Bearer ") ? auth.slice(7) : "";
        if (!env.UPLOAD_TOKEN || !constantTimeEqual(supplied, env.UPLOAD_TOKEN)) {
          return json({ error: "Unauthorized" }, 401);
        }

        const contentType = request.headers.get("Content-Type") || "";
        if (!contentType.startsWith("audio/") && contentType !== "application/octet-stream") {
          return json({ error: "Send an audio file using an audio/* content type." }, 415);
        }

        const declaredLength = Number(request.headers.get("Content-Length") || 0);
        const maxBytes = Number(env.MAX_UPLOAD_BYTES || 50 * 1024 * 1024);
        if (declaredLength > maxBytes) return json({ error: "File exceeds upload size limit." }, 413);

        const id = crypto.randomUUID();
        const extension = (contentType.split("/")[1] || "audio").replace(/[^a-z0-9.+-]/gi, "").slice(0, 12);
        const key = "recordings/" + id + "." + extension;
        const filename = request.headers.get("X-File-Name") || ("recording-" + id + "." + extension);
        const object = await env.RECORDINGS.put(key, request.body, {
          httpMetadata: { contentType },
          customMetadata: { filename: filename.slice(0, 180), uploadedAt: new Date().toISOString() }
        });

        try {
          await notifyByEmail(env, key, filename, object.size);
        } catch (emailError) {
          await env.RECORDINGS.delete(key);
          return json({ error: "Upload was rolled back because email notification failed." }, 502);
        }

        return json({ ok: true, id, size: object.size, notification: "sent" }, 201);
      }

      if (url.pathname === "/api/recordings/download" && request.method === "GET") {
        const key = url.searchParams.get("key") || "";
        const expires = Number(url.searchParams.get("expires") || 0);
        const signature = url.searchParams.get("signature") || "";
        if (!key.startsWith("recordings/") || key.includes("..") || !Number.isFinite(expires) ||
            expires < Math.floor(Date.now() / 1000) || expires > Math.floor(Date.now() / 1000) + 86400 ||
            !env.DOWNLOAD_SECRET) return json({ error: "Invalid or expired link." }, 403);

        const expected = await hmac(env.DOWNLOAD_SECRET, key + ":" + expires);
        if (!constantTimeEqual(signature, expected)) return json({ error: "Invalid or expired link." }, 403);

        const object = await env.RECORDINGS.get(key);
        if (!object) return json({ error: "Recording not found." }, 404);
        const headers = new Headers();
        object.writeHttpMetadata(headers);
        headers.set("Content-Disposition", 'attachment; filename="recording"');
        headers.set("Cache-Control", "private, no-store");
        return new Response(object.body, { headers });
      }

      return json({ error: "Not found" }, 404);
    } catch (error) {
      return json({ error: "Request could not be completed." }, 500);
    }
  }
};
