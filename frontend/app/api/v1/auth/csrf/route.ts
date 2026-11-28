import { randomBytes } from "node:crypto";
import { NextRequest, NextResponse } from "next/server";
import { CSRF_COOKIE } from "@/lib/server-bff";

export function GET(request: NextRequest) {
  const existingToken = request.cookies.get(CSRF_COOKIE)?.value;
  const csrfToken = existingToken && /^[A-Za-z0-9_-]{43}$/.test(existingToken)
    ? existingToken
    : randomBytes(32).toString("base64url");
  const response = NextResponse.json({ csrfToken });
  response.headers.set("Cache-Control", "no-store");
  response.cookies.set(CSRF_COOKIE, csrfToken, {
    httpOnly: false,
    secure: process.env.NODE_ENV === "production",
    sameSite: "lax",
    path: "/",
    maxAge: 60 * 60,
  });
  return response;
}
