import test from "node:test";
import assert from "node:assert/strict";
import { executeBrowserTool } from "../frontend/src/browserTools.ts";

const signal = new AbortController().signal;
const trusted = ["conv_from_socket", "call_from_provider", "operator-test-only", signal];

test("browser tool forwards only explicit arguments with the socket ID and idempotency key", async t => {
  const mocked = t.mock.method(globalThis, "fetch", async (path, request) => {
    assert.equal(path, "/operator/voice/execute_android_task");
    assert.equal(request.headers["X-Operator-Key"], trusted[2]);
    assert.deepEqual(JSON.parse(request.body), {
      conversation_id: trusted[0], request_id: trusted[1],
      action: "search_youtube", query: "OS scheduling",
    });
    return Response.json({status: "pending"});
  });
  const result = await executeBrowserTool("browser_execute_android_task",
    {action: "search_youtube", query: "OS scheduling"}, ...trusted);
  assert.equal(JSON.parse(result).status, "pending");
  assert.equal(mocked.mock.callCount(), 1);
});

test("model cannot choose the session, device, idempotency key or operator approval route", async t => {
  const mocked = t.mock.method(globalThis, "fetch", async () => Response.error());
  for (const name of ["conversation_id", "serial", "request_id"]) {
    await assert.rejects(executeBrowserTool("browser_execute_android_task", {[name]: "other"}, ...trusted));
  }
  await assert.rejects(executeBrowserTool("browser_approve", {}, ...trusted));
  assert.equal(mocked.mock.callCount(), 0);
});

test("gateway rejection is reported without echoing sensitive response data", async t => {
  t.mock.method(globalThis, "fetch", async () => Response.json({detail: "test-private"}, {status: 403}));
  await assert.rejects(executeBrowserTool("browser_pair_session", {pairing_code: "00000000"}, ...trusted),
    err => /denied/.test(err.message) && !err.message.includes("test-private"));
});
