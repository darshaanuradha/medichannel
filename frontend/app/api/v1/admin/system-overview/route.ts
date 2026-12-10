import { NextRequest } from "next/server";
import { forwardAdminRead, noStore } from "../_lib/admin-read";

/*
 * AD-04 (proposed — pending TL-01/TL-04 review): ADMIN system overview (event counts for the
 * last 24 hours). GET only, no query parameters.
 */
export async function GET(request: NextRequest) {
  if (request.nextUrl.search) {
    return noStore({ error: "Invalid audit request" }, 400);
  }
  return forwardAdminRead(request, "admin/system-overview");
}
