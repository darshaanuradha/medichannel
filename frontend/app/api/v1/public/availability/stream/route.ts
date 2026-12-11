import { NextRequest, NextResponse } from "next/server";
import {
  BackendConfigurationError,
  BackendUnavailableError,
  requestBackend,
} from "@/lib/server-bff";

export async function GET(request: NextRequest) {
  try {
    const upstream = await requestBackend("public/availability/stream", {
      method: "GET",
      headers: {
        Accept: "text/event-stream",
      },
      signal: request.signal,
    });
    if (!upstream.ok || !upstream.body) {
      return NextResponse.json(
        { error: "Availability stream is unavailable" },
        { status: 502, headers: { "Cache-Control": "no-store" } },
      );
    }
    return new Response(upstream.body, {
      status: 200,
      headers: {
        "Content-Type": "text/event-stream; charset=utf-8",
        "Cache-Control": "no-cache, no-transform",
        Connection: "keep-alive",
        "X-Accel-Buffering": "no",
      },
    });
  } catch (error) {
    if (error instanceof BackendConfigurationError) {
      return NextResponse.json(
        { error: "Server-side backend forwarding is not configured" },
        { status: 503, headers: { "Cache-Control": "no-store" } },
      );
    }
    if (error instanceof BackendUnavailableError) {
      return NextResponse.json(
        { error: "Availability stream is unavailable" },
        { status: 503, headers: { "Cache-Control": "no-store" } },
      );
    }
    return NextResponse.json(
      { error: "Availability stream closed" },
      { status: 503, headers: { "Cache-Control": "no-store" } },
    );
  }
}
