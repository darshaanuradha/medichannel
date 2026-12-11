import { NextRequest } from "next/server";
import { forwardAdminRead, noStore } from "../_lib/admin-read";
import { auditQuery } from "@/lib/admin-audit";

/*
 * AD-04 (proposed — pending TL-01/TL-04 review): read-only ADMIN audit log.
 *
 *   GET /api/v1/admin/audit-events?page=&size=&action=&actorId=&targetType=&targetId=&from=&to=
 *
 * Only GET exists. The query is validated strictly and rebuilt before it is forwarded; ADMIN
 * authorization is enforced by the backend.
 */

export async function GET(request: NextRequest) {
  const query = auditQuery(request.nextUrl.searchParams);
  if (!query) {
    return noStore({ error: "Invalid audit request" }, 400);
  }
  return forwardAdminRead(request, "admin/audit-events", query);
}
