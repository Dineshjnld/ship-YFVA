export async function call(
  path: string,
  key: string,
  body?: Record<string, string | boolean>,
  signal?: AbortSignal,
) {
  const response = await fetch("/operator/" + path, {
    method: body ? "POST" : "GET",
    headers: {
      "X-Operator-Key": key,
      ...(body ? { "Content-Type": "application/json" } : {}),
    },
    body: body ? JSON.stringify(body) : undefined,
    signal,
    cache: "no-store",
    redirect: "error",
  });
  if (!response.ok) {
    if (response.status === 401)
      throw Error("Access denied. Check the operator key.");
    const detail = await response.json().catch(() => null);
    throw Error(
      typeof detail?.detail === "string"
        ? detail.detail
        : "Gateway request failed (" + response.status + ").",
    );
  }
  return response.json();
}
