#!/usr/bin/env python3
"""
Homix Smart Task Manager v2.0 — Production Demo Data Seeder (Idempotent)
========================================================================
Creates a realistic enterprise tech-company demo dataset centered around
`pdkhangpc1304@gmail.com` (PRO), with `pdkhang.dev@gmail.com` (FREE) as a
secondary permission-testing account, and strictly excludes system admin
`hoamyngothi@gmail.com` from all workspaces, projects, tasks, and chats.

Features:
- 10 new Vietnamese demo users (@homix.vn, password: Homix@2026)
  (1 ENTERPRISE, 4 PRO, 5 FREE) with DiceBear initials avatars.
- 4 Workspaces (3 owned by pdkhangpc1304@gmail.com + 1 owned by hung.le@homix.vn
  where pdkhangpc1304 is a Member).
- 10 Projects (8 ACTIVE, 2 COMPLETED).
- 78 Tasks (61 root tasks + 17 subtasks) with realistic Kanban statuses,
  priorities, fractional positions, overdue & due-soon (24-48h) deadlines.
- Custom RBAC Roles, Role Permissions, and Member Permission Overrides.
- Threaded Comments (with replies & comment_likes), Task Logs, Workspace &
  Project Chat Messages.
- Live Demo Approval Hooks:
  * 1 PENDING Project Invitation to pdkhangpc1304@gmail.com (P10)
  * 1 PENDING Leave Request from khoa.do@homix.vn for Khang to Approve/Reject
  * 1 PENDING 2-step Project Deletion Request from minh.tran@homix.vn for P4
  * Unread Notifications (INVITATION, LEAVE_REQUEST, WORKSPACE, DEADLINE, COMMENT, ASSIGNMENT)
- Real readable documents (PDF, DOCX, XLSX, CSV, TXT, JSON) uploaded directly
  to MinIO (`smartmanager/documents/...`) and linked to workspace/project/task files.
- Realistic Payment Orders for the 5 newly added paid users (preserving all
  existing production payment_orders untouched).

Usage (run on Ubuntu production server where homix_postgres & homix_minio run):
  python3 seed_prod_demo.py --dry-run
  python3 seed_prod_demo.py --apply
"""

from __future__ import annotations

import argparse
import datetime as dt
import hashlib
import hmac
import io
import json
import os
import subprocess
import sys
import urllib.parse
import urllib.request
import uuid
import zipfile
from xml.sax.saxutils import escape as xml_escape

# =============================================================================
# 1. CONSTANTS & DETERMINISTIC UUID HELPER
# =============================================================================

SEED_NAMESPACE = uuid.UUID("a3f7b91c-4d8e-52f1-9c0e-202612220001")

# Verified BCrypt ($2a$10$) hash of "Homix@2026" (Spring Security BCryptPasswordEncoder compatible)
DEMO_PASSWORD_HASH = "$2a$10$WxaZ/fZYBAE9YPyNLui9BeEgkTFswbSuhg0mDbk..hbaqV1hpzNpy"

# Reference server time: 2026-12-22 12:30:00 (Asia/Ho_Chi_Minh)
NOW = dt.datetime(2026, 12, 22, 12, 30, 0)

PRIMARY_EMAIL = "pdkhangpc1304@gmail.com"
SECONDARY_EMAIL = "pdkhang.dev@gmail.com"
EXCLUDED_ADMIN_EMAIL = "hoamyngothi@gmail.com"


def det_uuid(key: str) -> str:
    return str(uuid.uuid5(SEED_NAMESPACE, key))


def ts(days_offset: float = 0, hours_offset: float = 0, exact: dt.datetime | None = None) -> str:
    val = exact if exact is not None else (NOW + dt.timedelta(days=days_offset, hours=hours_offset))
    return val.strftime("%Y-%m-%d %H:%M:%S")


def sql_str(val: str | None) -> str:
    if val is None:
        return "NULL"
    return "'" + str(val).replace("'", "''") + "'"


def sql_bool(val: bool) -> str:
    return "TRUE" if val else "FALSE"


def sql_uuid(val: str | None) -> str:
    if val is None:
        return "NULL"
    return f"'{val}'::uuid"


def sql_ts(val: str | None) -> str:
    if val is None:
        return "NULL"
    return f"'{val}'::timestamp"


# =============================================================================
# 2. REAL DOCUMENT GENERATORS (PURE STDLIB: PDF, DOCX, XLSX, CSV, TXT, JSON)
# =============================================================================

def _ascii_safe(text: str) -> str:
    """Transliterate Vietnamese accents to clean ASCII for core Type1 Helvetica PDF streams."""
    table = str.maketrans(
        "áàảãạăắằẳẵặâấầẩẫậéèẻẽẹêếềểễệíìỉĩịóòỏõọôốồổỗộơớờởỡợúùủũụưứừửữựýỳỷỹỵđ"
        "ÁÀẢÃẠĂẮẰẲẴẶÂẤẦẨẪẬÉÈẺẼẸÊẾỀỂỄỆÍÌỈĨỊÓÒỎÕỌÔỐỒỔỖỘƠỚỜỞỠỢÚÙỦŨỤƯỨỪỬỮỰÝỲỶỸỴĐ—–“”’",
        "aaaaaaaaaaaaaaaaaeeeeeeeeeeeiiiiiooooooooooooooooouuuuuuuuuuuyyyyyd"
        "AAAAAAAAAAAAAAAAAEEEEEEEEEEEIIIIIOOOOOOOOOOOOOOOOOUUUUUUUUUUUYYYYYD--\"\"'",
    )
    out = text.translate(table)
    return "".join(ch if 32 <= ord(ch) <= 126 else " " for ch in out)


def make_pdf_bytes(title: str, subtitle: str, sections: list[tuple[str, list[str]]]) -> bytes:
    """Build a valid, multi-section PDF 1.4 document readable by Chrome, Edge, Adobe, Preview."""
    lines: list[tuple[str, int, str]] = []
    lines.append(("F2", 16, _ascii_safe(title)))
    lines.append(("F1", 10, _ascii_safe(subtitle)))
    lines.append(("F1", 9, "Homix Smart Task Manager v2.0 | Tai lieu noi bo du an | 22/12/2026"))
    lines.append(("F1", 10, "-" * 86))
    for heading, bullets in sections:
        lines.append(("F1", 6, ""))
        lines.append(("F2", 12, _ascii_safe(heading)))
        for b in bullets:
            safe_b = _ascii_safe(b)
            while len(safe_b) > 84:
                cut = safe_b.rfind(" ", 0, 84)
                if cut < 30:
                    cut = 84
                lines.append(("F1", 10, safe_b[:cut]))
                safe_b = "  " + safe_b[cut:].lstrip()
            lines.append(("F1", 10, safe_b))

    def pdf_escape(s: str) -> str:
        return s.replace("\\", "\\\\").replace("(", "\\(").replace(")", "\\)")

    content_cmds = ["BT"]
    y = 780
    for font, size, txt in lines:
        if y < 60:
            break
        if txt:
            content_cmds.append(f"/{font} {size} Tf")
            content_cmds.append(f"1 0 0 1 48 {y} Tm")
            content_cmds.append(f"({pdf_escape(txt)}) Tj")
        y -= (size + 6)
    content_cmds.append("ET")
    stream_bytes = "\n".join(content_cmds).encode("latin-1")

    objs: list[bytes] = []
    objs.append(b"1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n")
    objs.append(b"2 0 obj\n<< /Type /Pages /Kids [3 0 R] /Count 1 >>\nendobj\n")
    objs.append(
        b"3 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] "
        b"/Resources << /Font << /F1 4 0 R /F2 5 0 R >> >> /Contents 6 0 R >>\nendobj\n"
    )
    objs.append(b"4 0 obj\n<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>\nendobj\n")
    objs.append(b"5 0 obj\n<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica-Bold >>\nendobj\n")
    objs.append(
        f"6 0 obj\n<< /Length {len(stream_bytes)} >>\nstream\n".encode("latin-1")
        + stream_bytes
        + b"\nendstream\nendobj\n"
    )

    buf = io.BytesIO()
    buf.write(b"%PDF-1.4\n%\xe2\xe3\xcf\xd3\n")
    offsets = [0]
    for obj in objs:
        offsets.append(buf.tell())
        buf.write(obj)
    xref_pos = buf.tell()
    buf.write(f"xref\n0 {len(objs) + 1}\n".encode("latin-1"))
    buf.write(b"0000000000 65535 f \n")
    for off in offsets[1:]:
        buf.write(f"{off:010d} 00000 n \n".encode("latin-1"))
    buf.write(
        f"trailer\n<< /Size {len(objs) + 1} /Root 1 0 R >>\nstartxref\n{xref_pos}\n%%EOF\n".encode("latin-1")
    )
    return buf.getvalue()


def make_docx_bytes(title: str, subtitle: str, sections: list[tuple[str, list[str]]]) -> bytes:
    """Build a valid Office Open XML (.docx) with full UTF-8 Vietnamese text."""
    paras: list[str] = []

    def p_xml(text: str, bold: bool = False, size_half_pt: int = 22) -> str:
        rpr = f"<w:rPr>{'<w:b/>' if bold else ''}<w:sz w:val=\"{size_half_pt}\"/></w:rPr>"
        return f"<w:p><w:r>{rpr}<w:t xml:space=\"preserve\">{xml_escape(text)}</w:t></w:r></w:p>"

    paras.append(p_xml(title, bold=True, size_half_pt=32))
    paras.append(p_xml(subtitle, bold=False, size_half_pt=20))
    paras.append(p_xml("Homix Smart Task Manager v2.0 — Cập nhật ngày 22/12/2026", bold=False, size_half_pt=18))
    paras.append(p_xml(""))
    for heading, bullets in sections:
        paras.append(p_xml(heading, bold=True, size_half_pt=26))
        for b in bullets:
            paras.append(p_xml(b, bold=False, size_half_pt=22))
        paras.append(p_xml(""))

    document_xml = (
        '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>'
        '<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">'
        f"<w:body>{''.join(paras)}<w:sectPr/></w:body></w:document>"
    )
    content_types = (
        '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>'
        '<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">'
        '<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>'
        '<Default Extension="xml" ContentType="application/xml"/>'
        '<Override PartName="/word/document.xml" '
        'ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>'
        "</Types>"
    )
    rels = (
        '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>'
        '<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">'
        '<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" '
        'Target="word/document.xml"/>'
        "</Relationships>"
    )

    buf = io.BytesIO()
    with zipfile.ZipFile(buf, "w", zipfile.ZIP_DEFLATED) as zf:
        zf.writestr("[Content_Types].xml", content_types)
        zf.writestr("_rels/.rels", rels)
        zf.writestr("word/document.xml", document_xml)
    return buf.getvalue()


def make_xlsx_bytes(sheet_name: str, rows: list[list[str | int | float]]) -> bytes:
    """Build a valid Office Open XML (.xlsx) with UTF-8 inline strings and numeric cells."""
    def col_letter(idx: int) -> str:
        res = ""
        n = idx + 1
        while n > 0:
            n, rem = divmod(n - 1, 26)
            res = chr(65 + rem) + res
        return res

    sheet_rows_xml: list[str] = []
    for r_idx, row in enumerate(rows, start=1):
        cells: list[str] = []
        for c_idx, val in enumerate(row):
            ref = f"{col_letter(c_idx)}{r_idx}"
            if isinstance(val, (int, float)):
                cells.append(f'<c r="{ref}"><v>{val}</v></c>')
            else:
                cells.append(f'<c r="{ref}" t="inlineStr"><is><t>{xml_escape(str(val))}</t></is></c>')
        sheet_rows_xml.append(f'<row r="{r_idx}">{"".join(cells)}</row>')

    sheet_xml = (
        '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>'
        '<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">'
        f'<sheetData>{"".join(sheet_rows_xml)}</sheetData>'
        "</worksheet>"
    )
    workbook_xml = (
        '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>'
        '<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" '
        'xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">'
        f'<sheets><sheet name="{xml_escape(sheet_name[:31])}" sheetId="1" r:id="rId1"/></sheets>'
        "</workbook>"
    )
    wb_rels = (
        '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>'
        '<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">'
        '<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" '
        'Target="worksheets/sheet1.xml"/>'
        "</Relationships>"
    )
    root_rels = (
        '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>'
        '<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">'
        '<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" '
        'Target="xl/workbook.xml"/>'
        "</Relationships>"
    )
    content_types = (
        '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>'
        '<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">'
        '<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>'
        '<Default Extension="xml" ContentType="application/xml"/>'
        '<Override PartName="/xl/workbook.xml" '
        'ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>'
        '<Override PartName="/xl/worksheets/sheet1.xml" '
        'ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>'
        "</Types>"
    )

    buf = io.BytesIO()
    with zipfile.ZipFile(buf, "w", zipfile.ZIP_DEFLATED) as zf:
        zf.writestr("[Content_Types].xml", content_types)
        zf.writestr("_rels/.rels", root_rels)
        zf.writestr("xl/workbook.xml", workbook_xml)
        zf.writestr("xl/_rels/workbook.xml.rels", wb_rels)
        zf.writestr("xl/worksheets/sheet1.xml", sheet_xml)
    return buf.getvalue()


# =============================================================================
# 3. PURE-STDLIB AWS SIGV4 S3 UPLOADER FOR MINIO
# =============================================================================

def s3_put_object(
    endpoint_host: str,
    endpoint_port: int,
    bucket: str,
    object_key: str,
    payload: bytes,
    content_type: str,
    access_key: str,
    secret_key: str,
    region: str = "us-east-1",
) -> None:
    now_utc = dt.datetime.now(dt.timezone.utc)
    amz_date = now_utc.strftime("%Y%m%dT%H%M%SZ")
    date_stamp = now_utc.strftime("%Y%m%d")
    service = "s3"

    host_header = f"{endpoint_host}:{endpoint_port}"
    canonical_uri = "/" + urllib.parse.quote(f"{bucket}/{object_key}", safe="/-_.~")
    payload_hash = hashlib.sha256(payload).hexdigest()

    canonical_headers = (
        f"content-type:{content_type}\n"
        f"host:{host_header}\n"
        f"x-amz-content-sha256:{payload_hash}\n"
        f"x-amz-date:{amz_date}\n"
    )
    signed_headers = "content-type;host;x-amz-content-sha256;x-amz-date"
    canonical_request = (
        f"PUT\n{canonical_uri}\n\n{canonical_headers}\n{signed_headers}\n{payload_hash}"
    )

    algorithm = "AWS4-HMAC-SHA256"
    credential_scope = f"{date_stamp}/{region}/{service}/aws4_request"
    string_to_sign = (
        f"{algorithm}\n{amz_date}\n{credential_scope}\n"
        f"{hashlib.sha256(canonical_request.encode('utf-8')).hexdigest()}"
    )

    def sign(key: bytes, msg: str) -> bytes:
        return hmac.new(key, msg.encode("utf-8"), hashlib.sha256).digest()

    k_date = sign(("AWS4" + secret_key).encode("utf-8"), date_stamp)
    k_region = sign(k_date, region)
    k_service = sign(k_region, service)
    k_signing = sign(k_service, "aws4_request")
    signature = hmac.new(k_signing, string_to_sign.encode("utf-8"), hashlib.sha256).hexdigest()

    auth_header = (
        f"{algorithm} Credential={access_key}/{credential_scope}, "
        f"SignedHeaders={signed_headers}, Signature={signature}"
    )

    url = f"http://{host_header}{canonical_uri}"
    req = urllib.request.Request(url, data=payload, method="PUT")
    req.add_header("Content-Type", content_type)
    req.add_header("x-amz-content-sha256", payload_hash)
    req.add_header("x-amz-date", amz_date)
    req.add_header("Authorization", auth_header)

    with urllib.request.urlopen(req, timeout=20) as resp:
        if resp.status not in (200, 204):
            raise RuntimeError(f"MinIO PUT failed for {object_key}: HTTP {resp.status}")


# =============================================================================
# 4. RUNTIME ENVIRONMENT DISCOVERY (DOCKER POSTGRES & MINIO)
# =============================================================================

def run_cmd(cmd: list[str], stdin_data: str | None = None) -> str:
    res = subprocess.run(
        cmd,
        input=stdin_data,
        text=True,
        capture_output=True,
        check=False,
    )
    if res.returncode != 0:
        raise RuntimeError(f"Command failed ({res.returncode}): {' '.join(cmd)}\nSTDERR: {res.stderr}")
    return res.stdout


def get_container_env(container: str) -> dict[str, str]:
    raw = run_cmd(["docker", "exec", container, "env"])
    env_map: dict[str, str] = {}
    for line in raw.splitlines():
        if "=" in line:
            k, v = line.split("=", 1)
            env_map[k] = v
    return env_map


def get_container_ip(container: str) -> str:
    out = run_cmd([
        "docker", "inspect", "-f",
        "{{range .NetworkSettings.Networks}}{{.IPAddress}}{{end}}",
        container,
    ]).strip()
    if not out:
        raise RuntimeError(f"Cannot resolve IP address for container {container}")
    return out


def fetch_existing_prod_users(pg_container: str, pg_user: str, pg_db: str) -> dict[str, str]:
    sql = "SELECT lower(email), id::text FROM users;"
    out = run_cmd([
        "docker", "exec", "-i", pg_container,
        "psql", "-U", pg_user, "-d", pg_db, "-tA", "-F", "|",
    ], stdin_data=sql)
    mapping: dict[str, str] = {}
    for line in out.splitlines():
        line = line.strip()
        if "|" in line:
            email, uid = line.split("|", 1)
            mapping[email.strip().lower()] = uid.strip()
    return mapping


# =============================================================================
# 5. COMPLETE DEMO DATASET SPECIFICATION
# =============================================================================

def build_dataset(primary_uid: str, secondary_uid: str) -> tuple[list[str], list[dict]]:
    """
    Returns:
      - sql_statements: list of idempotent SQL statements to execute in 1 transaction
      - minio_objects: list of dicts {key, content_type, data, size} to upload to MinIO
    """
    sql: list[str] = []
    minio_objects: list[dict] = []

    # -------------------------------------------------------------------------
    # A. 10 NEW DEMO USERS (1 ENTERPRISE, 4 PRO, 5 FREE)
    # -------------------------------------------------------------------------
    new_users = [
        # (key, email, fullname, plan, expires_offset_days, created_offset_days, role_title)
        ("hung", "hung.le@homix.vn", "Lê Hoàng Hưng", "ENTERPRISE", 328, -58, "Giám đốc Triển khai Enterprise"),
        ("minh", "minh.tran@homix.vn", "Trần Quang Minh", "PRO", 302, -55, "Tech Lead Backend"),
        ("linh", "linh.nguyen@homix.vn", "Nguyễn Khánh Linh", "PRO", 314, -52, "Product Designer / UI-UX Lead"),
        ("thao", "thao.pham@homix.vn", "Phạm Thu Thảo", "PRO", 323, -49, "Growth & Marketing Lead"),
        ("anh", "anh.hoang@homix.vn", "Hoàng Lan Anh", "PRO", 344, -46, "QA & Automation Lead"),
        ("duc", "duc.vo@homix.vn", "Võ Anh Đức", "FREE", None, -44, "Senior Frontend Engineer"),
        ("vy", "vy.dang@homix.vn", "Đặng Ngọc Bảo Vy", "FREE", None, -41, "Business Analyst"),
        ("tuan", "tuan.bui@homix.vn", "Bùi Quốc Tuấn", "FREE", None, -39, "DevOps & SRE Engineer"),
        ("khoa", "khoa.do@homix.vn", "Đỗ Đăng Khoa", "FREE", None, -35, "Fullstack Developer"),
        ("nhi", "nhi.truong@homix.vn", "Trương Yến Nhi", "FREE", None, -31, "Content & Community Specialist"),
    ]

    U: dict[str, str] = {
        "khang": primary_uid,
        "khang_dev": secondary_uid,
    }
    for ukey, email, fullname, plan, exp_days, cr_days, _ in new_users:
        uid = det_uuid(f"user:{email}")
        U[ukey] = uid
        avatar = f"https://api.dicebear.com/7.x/initials/svg?seed={urllib.parse.quote(fullname)}"
        exp_ts = ts(days_offset=exp_days) if exp_days is not None else None
        cr_ts = ts(days_offset=cr_days)
        sql.append(
            f"INSERT INTO users (id, email, password_hash, fullname, avatar_url, system_role, "
            f"subscription_plan, subscription_expires_at, subscription_auto_renew, created_at, updated_at) "
            f"VALUES ({sql_uuid(uid)}, {sql_str(email)}, {sql_str(DEMO_PASSWORD_HASH)}, {sql_str(fullname)}, "
            f"{sql_str(avatar)}, 'USER', {sql_str(plan)}, {sql_ts(exp_ts)}, TRUE, {sql_ts(cr_ts)}, {sql_ts(cr_ts)}) "
            f"ON CONFLICT (email) DO NOTHING;"
        )

    # -------------------------------------------------------------------------
    # B. 4 WORKSPACES (3 owned by pdkhangpc1304, 1 owned by hung.le)
    # -------------------------------------------------------------------------
    workspaces = [
        (
            "ws_core",
            "Homix Core — Phát Triển Sản Phẩm",
            "Không gian làm việc trung tâm của khối Kỹ thuật & Sản phẩm Homix: lộ trình phát hành v2.0, cổng thanh toán, thiết kế UI/UX và tích hợp AI.",
            "khang",
            -45,
        ),
        (
            "ws_infra",
            "Vận Hành Hạ Tầng Cloud & An Ninh",
            "Quản trị hạ tầng Docker/Nginx/PostgreSQL/Redis/MinIO, đường ống CI/CD, giám sát hiệu năng và kiểm toán bảo mật định kỳ.",
            "khang",
            -40,
        ),
        (
            "ws_growth",
            "Tăng Trưởng Sản Phẩm & Marketing 2026",
            "Điều phối chiến dịch ra mắt Homix v2.0, tối ưu chuyển đổi gói Pro/Enterprise, nội dung SEO và chuỗi hội thảo khách hàng.",
            "khang",
            -36,
        ),
        (
            "ws_ent",
            "Triển Khai Dự Án Khách Hàng Enterprise",
            "Triển khai riêng biệt (On-Premise / Private Cloud), tích hợp SSO, đào tạo và vận hành SLA 99.9% cho khách hàng doanh nghiệp lớn.",
            "hung",
            -30,
        ),
    ]

    W: dict[str, str] = {}
    for wkey, name, desc, owner_key, cr_days in workspaces:
        wid = det_uuid(f"workspace:{wkey}")
        W[wkey] = wid
        cr_ts = ts(days_offset=cr_days)
        sql.append(
            f"INSERT INTO workspaces (id, name, description, owner_id, created_at, updated_at) "
            f"VALUES ({sql_uuid(wid)}, {sql_str(name)}, {sql_str(desc)}, {sql_uuid(U[owner_key])}, "
            f"{sql_ts(cr_ts)}, {sql_ts(cr_ts)}) "
            f"ON CONFLICT (id) DO NOTHING;"
        )

    # -------------------------------------------------------------------------
    # C. CUSTOM WORKSPACE RBAC ROLES & PERMISSIONS
    # -------------------------------------------------------------------------
    custom_roles = [
        (
            "role_tech_lead", "ws_core", "Tech Lead",
            "Quản lý kỹ thuật dự án, phê duyệt phân rã task, mời thành viên và điều phối release.",
            [
                "WORKSPACE_VIEW", "PROJECT_VIEW", "PROJECT_CREATE", "PROJECT_UPDATE",
                "TASK_VIEW", "TASK_CREATE", "TASK_EDIT", "TASK_DELETE",
                "TASK_COMMENT_CREATE", "TASK_COMMENT_DELETE", "WORKSPACE_MEMBER_INVITE",
            ],
        ),
        (
            "role_designer", "ws_core", "Product Designer",
            "Thiết kế giao diện UI/UX, tạo và cập nhật thẻ công việc thiết kế, trao đổi trên Kanban.",
            [
                "WORKSPACE_VIEW", "PROJECT_VIEW", "TASK_VIEW",
                "TASK_CREATE", "TASK_EDIT", "TASK_COMMENT_CREATE",
            ],
        ),
        (
            "role_qa", "ws_core", "QA & Kiểm Thử",
            "Tạo bug report, cập nhật trạng thái kiểm thử và bình luận xác minh chất lượng (không xóa dự án).",
            [
                "WORKSPACE_VIEW", "PROJECT_VIEW", "TASK_VIEW",
                "TASK_CREATE", "TASK_EDIT", "TASK_COMMENT_CREATE",
            ],
        ),
        (
            "role_sre", "ws_infra", "SRE Engineer",
            "Vận hành CI/CD, hạ tầng và sự cố production trong khối Cloud & An ninh.",
            [
                "WORKSPACE_VIEW", "PROJECT_VIEW", "PROJECT_UPDATE",
                "TASK_VIEW", "TASK_CREATE", "TASK_EDIT", "TASK_COMMENT_CREATE",
            ],
        ),
        (
            "role_content", "ws_growth", "Content Editor",
            "Biên tập nội dung chiến dịch, lịch đăng bài và tài liệu truyền thông.",
            [
                "WORKSPACE_VIEW", "PROJECT_VIEW", "TASK_VIEW",
                "TASK_CREATE", "TASK_EDIT", "TASK_COMMENT_CREATE",
            ],
        ),
    ]

    R: dict[str, str] = {}
    for rkey, wkey, rname, rdesc, perms in custom_roles:
        rid = det_uuid(f"ws_role:{rkey}")
        R[rkey] = rid
        cr_ts = ts(days_offset=-35)
        sql.append(
            f"INSERT INTO workspace_roles (id, workspace_id, name, description, created_at) "
            f"VALUES ({sql_uuid(rid)}, {sql_uuid(W[wkey])}, {sql_str(rname)}, {sql_str(rdesc)}, {sql_ts(cr_ts)}) "
            f"ON CONFLICT (id) DO NOTHING;"
        )
        for p in perms:
            sql.append(
                f"INSERT INTO workspace_role_permissions (role_id, permission) "
                f"VALUES ({sql_uuid(rid)}, {sql_str(p)}) ON CONFLICT DO NOTHING;"
            )

    # -------------------------------------------------------------------------
    # D. WORKSPACE MEMBERS & PERMISSION OVERRIDES
    # -------------------------------------------------------------------------
    # (wkey, ukey, base_role, custom_role_key_or_None)
    ws_members = [
        # WS1: Homix Core (Owner: khang)
        ("ws_core", "khang", "ADMIN", None),
        ("ws_core", "minh", "MEMBER", "role_tech_lead"),
        ("ws_core", "linh", "MEMBER", "role_designer"),
        ("ws_core", "duc", "MEMBER", None),
        ("ws_core", "vy", "MEMBER", None),
        ("ws_core", "anh", "MEMBER", "role_qa"),
        ("ws_core", "khoa", "MEMBER", None),
        ("ws_core", "tuan", "MEMBER", None),
        ("ws_core", "khang_dev", "MEMBER", "role_qa"),
        # WS2: Cloud & An Ninh (Owner: khang)
        ("ws_infra", "khang", "ADMIN", None),
        ("ws_infra", "tuan", "ADMIN", None),
        ("ws_infra", "minh", "MEMBER", "role_sre"),
        ("ws_infra", "anh", "MEMBER", None),
        ("ws_infra", "khoa", "MEMBER", "role_sre"),
        ("ws_infra", "khang_dev", "VIEWER", None),
        # WS3: Growth & Marketing (Owner: khang)
        ("ws_growth", "khang", "ADMIN", None),
        ("ws_growth", "thao", "ADMIN", None),
        ("ws_growth", "linh", "MEMBER", None),
        ("ws_growth", "nhi", "MEMBER", "role_content"),
        ("ws_growth", "vy", "MEMBER", None),
        ("ws_growth", "hung", "VIEWER", None),
        # WS4: Enterprise Implementation (Owner: hung; khang is MEMBER!)
        ("ws_ent", "hung", "ADMIN", None),
        ("ws_ent", "khang", "MEMBER", None),
        ("ws_ent", "vy", "MEMBER", None),
        ("ws_ent", "minh", "MEMBER", None),
        ("ws_ent", "tuan", "MEMBER", None),
        ("ws_ent", "anh", "MEMBER", None),
    ]

    for idx, (wkey, ukey, base_role, rkey) in enumerate(ws_members):
        rid = R[rkey] if rkey else None
        cr_ts = ts(days_offset=-30 + (idx % 10))
        sql.append(
            f"INSERT INTO workspace_members (workspace_id, user_id, role, role_id, created_at) "
            f"VALUES ({sql_uuid(W[wkey])}, {sql_uuid(U[ukey])}, {sql_str(base_role)}, {sql_uuid(rid)}, {sql_ts(cr_ts)}) "
            f"ON CONFLICT (workspace_id, user_id) DO NOTHING;"
        )

    # Explicit Member Permission Overrides (great for demoing fine-grained RBAC!)
    overrides = [
        ("ws_core", "duc", "TASK_DELETE", True),
        ("ws_core", "vy", "PROJECT_UPDATE", True),
        ("ws_core", "khang_dev", "TASK_DELETE", False),
        ("ws_core", "khang_dev", "WORKSPACE_MEMBER_INVITE", False),
        ("ws_growth", "nhi", "TASK_COMMENT_DELETE", True),
    ]
    for wkey, ukey, perm, allowed in overrides:
        sql.append(
            f"INSERT INTO workspace_member_permissions (workspace_id, user_id, permission, is_allowed) "
            f"VALUES ({sql_uuid(W[wkey])}, {sql_uuid(U[ukey])}, {sql_str(perm)}, {sql_bool(allowed)}) "
            f"ON CONFLICT (workspace_id, user_id, permission) DO NOTHING;"
        )

    # -------------------------------------------------------------------------
    # E. 10 PROJECTS (8 ACTIVE, 2 COMPLETED) & PROJECT MEMBERS
    # -------------------------------------------------------------------------
    projects = [
        # WS1 (4 projects)
        (
            "p_homix_v2", "ws_core",
            "Nền Tảng Homix v2.0 — Release Q4/2026",
            "Dự án trọng điểm hoàn thiện Homix v2.0: Kanban thời gian thực WebSocket, trợ lý AI phân rã subtask & báo cáo tiến độ chạy nền, phân quyền RBAC 12 quyền và tối ưu trải nghiệm đa thiết bị.",
            "ACTIVE", -38,
            [("khang", "ADMIN"), ("minh", "ADMIN"), ("linh", "MEMBER"), ("duc", "MEMBER"),
             ("vy", "MEMBER"), ("anh", "MEMBER"), ("khoa", "MEMBER"), ("tuan", "MEMBER"), ("khang_dev", "MEMBER")],
        ),
        (
            "p_payment", "ws_core",
            "Cổng Thanh Toán VNPay & PayPal v2",
            "Tích hợp thanh toán tự động gói Pro/Enterprise qua VNPay IPN, PayPal Capture, quản lý gia hạn gói tự động, hủy tự động gia hạn và hóa đơn điện tử.",
            "ACTIVE", -32,
            [("khang", "ADMIN"), ("minh", "ADMIN"), ("duc", "MEMBER"), ("anh", "MEMBER"), ("khoa", "MEMBER")],
        ),
        (
            "p_design", "ws_core",
            "Hệ Thống Thiết Kế UI/UX Token v4",
            "Chuẩn hóa bộ Design Tokens Light/Dark Mode, hệ thống icon, sidebar 2 tầng và bộ component Kanban Accessibility đạt chuẩn WCAG 2.1 AA.",
            "COMPLETED", -42,
            [("khang", "ADMIN"), ("linh", "ADMIN"), ("duc", "MEMBER"), ("vy", "MEMBER")],
        ),
        (
            "p_legacy_webhook", "ws_core",
            "Phân Hệ Thử Nghiệm Tích Hợp Webhook Legacy",
            "Dự án thử nghiệm Webhook v1 trước khi hợp nhất vào Homix v2.0. Đang chờ Admin Workspace phê duyệt xóa theo quy trình 2 bước.",
            "ACTIVE", -35,
            [("khang", "ADMIN"), ("minh", "ADMIN"), ("khoa", "MEMBER")],
        ),
        # WS2 (2 projects)
        (
            "p_cicd", "ws_infra",
            "Triển Khai Production & Đường Ống CI/CD",
            "Xây dựng stack Docker Production (Nginx Reverse Proxy, PostgreSQL 15, Redis 7, MinIO S3, Cloudflare Tunnel) và tự động hóa kiểm thử GitHub Actions.",
            "ACTIVE", -34,
            [("khang", "ADMIN"), ("tuan", "ADMIN"), ("minh", "MEMBER"), ("khoa", "MEMBER"), ("khang_dev", "VIEWER")],
        ),
        (
            "p_security", "ws_infra",
            "Kiểm Toán Bảo Mật & Tuân Thủ OWASP 2026",
            "Rà soát bảo mật JWT Blacklist fail-closed, Rate Limiting, chống Path Traversal MinIO, kiểm soát phân quyền @PreAuthorize và diễn tập sao lưu phục hồi dữ liệu.",
            "ACTIVE", -26,
            [("khang", "ADMIN"), ("tuan", "ADMIN"), ("anh", "MEMBER"), ("minh", "MEMBER"), ("khang_dev", "VIEWER")],
        ),
        # WS3 (2 projects)
        (
            "p_launch", "ws_growth",
            "Chiến Dịch Ra Mắt Homix v2.0 Q4/2026",
            "Kế hoạch truyền thông đa kênh, Landing Page giới thiệu tính năng AI Report, video demo sản phẩm và chương trình ưu đãi mã giảm giá HOMIX2026.",
            "ACTIVE", -28,
            [("khang", "ADMIN"), ("thao", "ADMIN"), ("linh", "MEMBER"), ("nhi", "MEMBER"), ("vy", "MEMBER"), ("hung", "VIEWER")],
        ),
        (
            "p_webinar", "ws_growth",
            "Hội Thảo Trực Tuyến Quản Trị Dự Án AI",
            "Tổ chức Webinar chuyên đề ứng dụng AI trong quản trị Sprint và tối ưu năng suất đội ngũ kỹ thuật với hơn 350 khách mời doanh nghiệp tham dự.",
            "COMPLETED", -35,
            [("khang", "ADMIN"), ("thao", "ADMIN"), ("nhi", "MEMBER"), ("linh", "MEMBER")],
        ),
        # WS4 (2 projects — owned by hung.le; khang is member of P9, invited to P10!)
        (
            "p_minhlong", "ws_ent",
            "Triển Khai Homix cho Tập Đoàn Minh Long",
            "Triển khai gói Enterprise cho 250 nhân sự của Tập Đoàn Minh Long: phân quyền 8 phòng ban, di trú dữ liệu từ Excel/Trello và đào tạo vận hành.",
            "ACTIVE", -24,
            [("hung", "ADMIN"), ("khang", "MEMBER"), ("vy", "MEMBER"), ("minh", "MEMBER"), ("tuan", "MEMBER"), ("anh", "MEMBER")],
        ),
        (
            "p_phuongdong", "ws_ent",
            "Tích Hợp SSO & ERP cho Ngân Hàng Phương Đông",
            "Dự án tư vấn & triển khai tích hợp đăng nhập một lần OAuth2/OIDC và đồng bộ tiến độ dự án với hệ thống ERP nội bộ Ngân Hàng Phương Đông.",
            "ACTIVE", -12,
            # Intentionally exclude "khang" here so PENDING INVITATION to pdkhangpc1304 can be accepted live!
            [("hung", "ADMIN"), ("vy", "MEMBER"), ("minh", "MEMBER"), ("tuan", "MEMBER")],
        ),
    ]

    P: dict[str, str] = {}
    for pkey, wkey, pname, pdesc, status, cr_days, members in projects:
        pid = det_uuid(f"project:{pkey}")
        P[pkey] = pid
        cr_ts = ts(days_offset=cr_days)
        up_ts = ts(days_offset=max(cr_days + 5, -1))
        sql.append(
            f"INSERT INTO projects (id, name, description, workspace_id, status, created_at, updated_at) "
            f"VALUES ({sql_uuid(pid)}, {sql_str(pname)}, {sql_str(pdesc)}, {sql_uuid(W[wkey])}, "
            f"{sql_str(status)}, {sql_ts(cr_ts)}, {sql_ts(up_ts)}) "
            f"ON CONFLICT (id) DO NOTHING;"
        )
        for ukey, prole in members:
            sql.append(
                f"INSERT INTO project_members (project_id, user_id, role, created_at) "
                f"VALUES ({sql_uuid(pid)}, {sql_uuid(U[ukey])}, {sql_str(prole)}, {sql_ts(cr_ts)}) "
                f"ON CONFLICT (project_id, user_id) DO NOTHING;"
            )

    # -------------------------------------------------------------------------
    # F. 78 TASKS (61 ROOT TASKS + 17 SUBTASKS)
    # -------------------------------------------------------------------------
    # Tuple format:
    # (tkey, pkey, parent_tkey, title, desc, status, priority, assignee, creator, due_days, created_days, reminded)
    tasks_spec = [
        # === P1: Nền Tảng Homix v2.0 — Release Q4/2026 (18 tasks: 13 root + 5 subtasks) ===
        (
            "t_p1_01", "p_homix_v2", None,
            "Hoàn thiện kiến trúc WebSocket STOMP đồng bộ Kanban thời gian thực",
            "Triển khai channel /topic/projects/{id} kèm AuthChannelInterceptor xác thực JWT khi SUBSCRIBE và kiểm tra quyền thành viên dự án.",
            "DONE", "HIGH", "minh", "khang", -10, -34, True,
        ),
        (
            "t_p1_02", "p_homix_v2", None,
            "Xây dựng tính năng AI Báo cáo tiến độ chạy nền kèm thông báo real-time",
            "Cho phép bấm tạo báo cáo AI bằng OpenRouter chạy bất đồng bộ bằng Redis lock, lưu kết quả cache và gửi thông báo khi người dùng rời màn hình.",
            "DONE", "HIGH", "khang", "khang", -4, -22, True,
        ),
        (
            "t_p1_02_s1", "p_homix_v2", "t_p1_02",
            "Thiết kế Redis distributed lock chống bấm tạo báo cáo AI trùng lặp",
            "Sử dụng SET NX EX 300s cho key ai_report_lock:{projectId} và tự động giải phóng lock khi worker hoàn tất hoặc lỗi.",
            "DONE", "MEDIUM", "minh", "khang", -6, -21, True,
        ),
        (
            "t_p1_02_s2", "p_homix_v2", "t_p1_02",
            "Bổ sung UI theo dõi trạng thái RUNNING/COMPLETED trên thanh Header dự án",
            "Hiển thị spinner khi báo cáo đang chạy nền và tự động cập nhật nội dung Markdown khi nhận sự kiện WebSocket.",
            "DONE", "MEDIUM", "duc", "khang", -4, -19, True,
        ),
        (
            "t_p1_03", "p_homix_v2", None,
            "Tối ưu truy vấn Kanban Board & Fractional Positioning tránh lệch thứ tự",
            "Áp dụng composite index (project_id, status, position) và scheduler tự động chuẩn hóa khoảng cách position khi nhỏ hơn 0.001.",
            "DONE", "HIGH", "minh", "khang", -7, -25, True,
        ),
        (
            "t_p1_04", "p_homix_v2", None,
            "Xây dựng chế độ xem Danh sách (List View) song song với Kanban Board",
            "Cho phép chuyển đổi mượt mà giữa Board View và List View, hỗ trợ sắp xếp theo độ ưu tiên, hạn chót và người phụ trách.",
            "DONE", "MEDIUM", "duc", "linh", -5, -20, True,
        ),
        (
            "t_p1_05", "p_homix_v2", None,
            "Tích hợp trình xuất báo cáo Excel & PDF tiến độ dự án theo bộ lọc",
            "Xuất danh sách công việc theo trạng thái, người phụ trách và tỷ lệ hoàn thành để gửi lãnh đạo vào cuối tuần.",
            "IN_PROGRESS", "URGENT", "khang", "khang", -1.5, -14, True,  # OVERDUE!
        ),
        (
            "t_p1_05_s1", "p_homix_v2", "t_p1_05",
            "Hoàn thiện template Excel có cột trạng thái và công thức tổng hợp KPI",
            "Tự động tính tỷ lệ hoàn thành theo từng thành viên và tô màu cảnh báo các task quá hạn.",
            "DONE", "HIGH", "vy", "khang", -3, -13, True,
        ),
        (
            "t_p1_05_s2", "p_homix_v2", "t_p1_05",
            "Kiểm thử xuất file PDF tiếng Việt có dấu không lỗi font Unicode",
            "Kiểm tra hiển thị bảng dài nhiều trang trên Chrome, Edge và Safari.",
            "IN_PROGRESS", "HIGH", "anh", "khang", 0.5, -10, False,  # DUE TODAY!
        ),
        (
            "t_p1_06", "p_homix_v2", None,
            "Hoàn thiện bộ lọc nhanh Quick Filters trên 2-tier Kanban Header",
            "Hỗ trợ lọc đa điều kiện: Công việc của tôi, Quá hạn, Ưu tiên Khẩn cấp và tìm kiếm tức thì theo tiêu đề.",
            "IN_PROGRESS", "HIGH", "duc", "khang", 1.0, -12, False,  # DUE IN 24h!
        ),
        (
            "t_p1_07", "p_homix_v2", None,
            "Tinh chỉnh phân quyền RBAC 12 quyền chi tiết & giao diện Role Matrix",
            "Hiển thị rõ quyền kế thừa từ vai trò tùy chỉnh và quyền ghi đè (override) ở cấp từng thành viên Workspace.",
            "IN_PROGRESS", "URGENT", "minh", "khang", -2.0, -16, True,  # OVERDUE!
        ),
        (
            "t_p1_07_s1", "p_homix_v2", "t_p1_07",
            "Viết kiểm thử tích hợp SecurityService cho 12 tổ hợp quyền ưu tiên",
            "Đảm bảo override từ chối (is_allowed=false) luôn chặn quyền kể cả khi vai trò tùy chỉnh cho phép.",
            "IN_PROGRESS", "HIGH", "khang_dev", "minh", 0.8, -9, False,  # DUE SOON!
        ),
        (
            "t_p1_08", "p_homix_v2", None,
            "Cải tiến cơ chế tải tệp đính kèm MinIO Rewrite Presigned URL qua Nginx",
            "Đảm bảo chữ ký AWSv4 hợp lệ khi truy cập từ domain https://homix.kamy.space thông qua Cloudflare Tunnel.",
            "DONE", "HIGH", "tuan", "khang", -3, -15, True,
        ),
        (
            "t_p1_09", "p_homix_v2", None,
            "Kiểm thử hồi quy toàn trình (E2E) các luồng đăng nhập, Kanban & Chat",
            "Chạy kịch bản kiểm thử tự động trên môi trường staging trước khi công bố bản Release Candidate v2.0.",
            "IN_PROGRESS", "HIGH", "anh", "khang", 1.5, -8, False,  # DUE IN 36h!
        ),
        (
            "t_p1_10", "p_homix_v2", None,
            "Bổ sung tính năng kéo thả tệp trực tiếp vào khung thảo luận Task",
            "Hỗ trợ kéo thả ảnh PNG/JPEG/PDF vào mục bình luận và hiển thị xem trước kích thước gọn.",
            "TODO", "MEDIUM", "duc", "linh", 4.0, -7, False,
        ),
        (
            "t_p1_11", "p_homix_v2", None,
            "Thiết kế luồng hướng dẫn Onboarding tương tác cho người dùng mới",
            "Tạo checklist 4 bước: Tạo Workspace, Mời thành viên, Tạo Task đầu tiên và Thử AI tạo Subtask.",
            "TODO", "MEDIUM", "linh", "vy", 6.0, -6, False,
        ),
        (
            "t_p1_12", "p_homix_v2", None,
            "Nâng cấp tìm kiếm toàn cục AI Semantic Search theo từ khóa ngữ nghĩa",
            "Cho phép tìm nhanh công việc và tài liệu liên quan trong dự án bằng câu hỏi tự nhiên tiếng Việt.",
            "TODO", "HIGH", "khoa", "khang", 9.0, -5, False,
        ),
        (
            "t_p1_13", "p_homix_v2", None,
            "Hoàn thiện tài liệu phát hành Release Notes v2.0 & kịch bản bảo vệ",
            "Tổng hợp danh sách tính năng nổi bật, thông số hiệu năng và kịch bản demo thực tế cho hội đồng.",
            "TODO", "HIGH", "khang", "khang", 2.0, -4, False,  # DUE IN 48h!
        ),

        # === P2: Cổng Thanh Toán VNPay & PayPal v2 (9 tasks: 7 root + 2 subtasks) ===
        (
            "t_p2_01", "p_payment", None,
            "Tích hợp thanh toán PayPal Checkout SDK & xác thực Capture phía máy chủ",
            "Đối chiếu số tiền USD thực thu theo gói PRO/ENTERPRISE và chu kỳ monthly/annual trước khi kích hoạt nâng cấp.",
            "DONE", "URGENT", "khang", "khang", -5, -28, True,
        ),
        (
            "t_p2_02", "p_payment", None,
            "Xây dựng API xác thực chữ ký HMAC-SHA512 cho VNPay IPN & Return URL",
            "Chống giả mạo kết quả thanh toán, xử lý idempotency khi VNPay gọi lại IPN nhiều lần.",
            "DONE", "HIGH", "minh", "khang", -8, -29, True,
        ),
        (
            "t_p2_03", "p_payment", None,
            "Triển khai tính năng Hủy tự động gia hạn gói cước (Cancel Auto-Renew)",
            "Người dùng có thể tắt tự động gia hạn nhưng vẫn giữ quyền lợi gói PRO/ENTERPRISE đến hết ngày hết hạn.",
            "DONE", "HIGH", "khang", "khang", -2, -14, True,
        ),
        (
            "t_p2_04", "p_payment", None,
            "Xử lý đối soát đơn hàng PENDING quá 24 giờ sang trạng thái CANCELLED",
            "Viết job định kỳ tự động dọn dẹp các phiên thanh toán bị bỏ dở để thống kê doanh thu chính xác.",
            "IN_PROGRESS", "HIGH", "khoa", "minh", -1.0, -11, True,  # OVERDUE!
        ),
        (
            "t_p2_04_s1", "p_payment", "t_p2_04",
            "Bổ sung truy vấn tìm đơn hàng PENDING tạo trước 24 giờ có index",
            "Tối ưu truy vấn PaymentOrderRepository tránh full table scan khi số lượng giao dịch tăng.",
            "DONE", "MEDIUM", "khoa", "minh", -2, -10, True,
        ),
        (
            "t_p2_04_s2", "p_payment", "t_p2_04",
            "Viết unit test mô phỏng giao dịch VNPay hết hạn và kiểm tra log audit",
            "Bao phủ các trường hợp timeout, hủy bởi người dùng và giao dịch thành công ngay phút chót.",
            "IN_PROGRESS", "MEDIUM", "anh", "minh", 1.2, -7, False,  # DUE SOON!
        ),
        (
            "t_p2_05", "p_payment", None,
            "Hiển thị lịch sử giao dịch & nút tải biên lai thanh toán ở trang Hồ sơ",
            "Cho phép người dùng xem danh sách các giao dịch đã thực hiện, mã đơn hàng và trạng thái thanh toán.",
            "IN_PROGRESS", "MEDIUM", "duc", "khang", 2.5, -9, False,
        ),
        (
            "t_p2_06", "p_payment", None,
            "Tích hợp mã giảm giá linh hoạt theo chiến dịch (HOMIX2026 / EARLYBIRD)",
            "Chuyển cấu hình voucher từ hardcode sang bảng quản trị có giới hạn lượt dùng và ngày hết hạn.",
            "TODO", "MEDIUM", "minh", "khang", 7.0, -5, False,
        ),
        (
            "t_p2_07", "p_payment", None,
            "Kiểm thử toàn diện luồng hạ gói tự động khi hết hạn thuê bao",
            "Xác minh SubscriptionExpirationScheduler gửi email nhắc trước 3 ngày và hạ về FREE đúng hạn.",
            "TODO", "HIGH", "anh", "khang", 4.5, -4, False,
        ),

        # === P3: Hệ Thống Thiết Kế UI/UX Token v4 (6 tasks — COMPLETED) ===
        (
            "t_p3_01", "p_design", None,
            "Chuẩn hóa bảng màu Semantic Tokens cho giao diện Sáng & Tối",
            "Định nghĩa biến CSS nền, bề mặt nổi, đường viền và độ tương phản văn bản tối thiểu 4.5:1.",
            "DONE", "HIGH", "linh", "khang", -22, -40, True,
        ),
        (
            "t_p3_02", "p_design", None,
            "Thiết kế lại cấu trúc Sidebar điều hướng & Workspace Breadcrumbs",
            "Giảm thao tác chuyển đổi giữa các Workspace và Dự án xuống còn 1 lần nhấp chuột.",
            "DONE", "HIGH", "linh", "khang", -18, -36, True,
        ),
        (
            "t_p3_03", "p_design", None,
            "Tối ưu trải nghiệm Responsive trên điện thoại & máy tính bảng",
            "Chuyển thanh điều hướng sang ngăn kéo trượt mượt và tối ưu vuốt ngang các cột Kanban.",
            "DONE", "MEDIUM", "duc", "linh", -14, -32, True,
        ),
        (
            "t_p3_04", "p_design", None,
            "Xây dựng bộ trạng thái trống (Empty States) & Skeleton Loading",
            "Giảm cảm giác chờ tải trang bằng khung xương đồng bộ ở bảng Kanban, hộp chat và danh sách tệp.",
            "DONE", "MEDIUM", "duc", "linh", -12, -29, True,
        ),
        (
            "t_p3_05", "p_design", None,
            "Kiểm định truy cập bàn phím (Keyboard Navigation & Focus Ring)",
            "Đảm bảo đóng modal bằng phím Esc và di chuyển qua các nút hành động bằng phím Tab.",
            "DONE", "LOW", "vy", "linh", -10, -26, True,
        ),
        (
            "t_p3_06", "p_design", None,
            "Đóng gói tài liệu Design System Guide & bàn giao cho nhóm Frontend",
            "Lưu trữ đầy đủ guideline sử dụng token và quy tắc đặt tên component lên kho tài liệu chung.",
            "DONE", "MEDIUM", "linh", "khang", -8, -24, True,
        ),

        # === P4: Phân Hệ Thử Nghiệm Tích Hợp Webhook Legacy (4 tasks — pending deletion!) ===
        (
            "t_p4_01", "p_legacy_webhook", None,
            "Kiểm kê toàn bộ endpoint Webhook v1 đang còn kết nối",
            "Xác nhận không còn khách hàng nào gọi vào endpoint thử nghiệm cũ trước khi đề xuất xóa dự án.",
            "DONE", "MEDIUM", "minh", "minh", -12, -30, True,
        ),
        (
            "t_p4_02", "p_legacy_webhook", None,
            "Di trú cấu hình thông báo sự kiện sang hệ thống STOMP v2.0",
            "Chuyển đổi payload thông báo và khóa bí mật sang dịch vụ thông báo mới.",
            "DONE", "HIGH", "khoa", "minh", -8, -26, True,
        ),
        (
            "t_p4_03", "p_legacy_webhook", None,
            "Sao lưu nhật ký log thử nghiệm Webhook giai đoạn tháng 11/2026",
            "Xuất file lưu trữ log kiểm thử lên kho tài liệu chung trước khi đóng phân hệ.",
            "DONE", "LOW", "khoa", "minh", -5, -20, True,
        ),
        (
            "t_p4_04", "p_legacy_webhook", None,
            "Trình Admin Workspace phê duyệt xóa dự án thử nghiệm (quy trình 2 bước)",
            "Đã gửi yêu cầu xóa dự án để giải phóng danh sách dự án hoạt động trong Workspace Homix Core.",
            "IN_PROGRESS", "LOW", "minh", "minh", 2.0, -3, False,
        ),

        # === P5: Triển Khai Production & Đường Ống CI/CD (9 tasks: 7 root + 2 subtasks) ===
        (
            "t_p5_01", "p_cicd", None,
            "Cấu hình docker-compose.prod.yml với Nginx Reverse Proxy & Cloudflare Tunnel",
            "Định tuyến /api, /ws và /smartmanager an toàn qua một cổng nội bộ duy nhất ra https://homix.kamy.space.",
            "DONE", "URGENT", "tuan", "khang", -12, -32, True,
        ),
        (
            "t_p5_02", "p_cicd", None,
            "Thiết lập đường ống GitHub Actions kiểm thử Backend & Build Frontend",
            "Chạy PostgreSQL & Redis service container trong CI, kiểm tra schema 22 bảng và chạy toàn bộ JUnit tests.",
            "DONE", "HIGH", "tuan", "khang", -9, -28, True,
        ),
        (
            "t_p5_03", "p_cicd", None,
            "Tự động hóa lịch sao lưu PostgreSQL hằng ngày & xoay vòng 14 ngày",
            "Thiết lập cronjob pg_dump nén gzip và kiểm tra tính toàn vẹn bản sao lưu định kỳ mỗi chủ nhật.",
            "IN_PROGRESS", "URGENT", "tuan", "khang", 0.7, -14, False,  # DUE TODAY!
        ),
        (
            "t_p5_03_s1", "p_cicd", "t_p5_03",
            "Viết script sao lưu pg_dump tự động lưu phân vùng riêng",
            "Ghi nhận kích thước bản sao lưu và gửi cảnh báo nếu dung lượng giảm bất thường.",
            "DONE", "HIGH", "tuan", "tuan", -2, -12, True,
        ),
        (
            "t_p5_03_s2", "p_cicd", "t_p5_03",
            "Diễn tập phục hồi dữ liệu trên container PostgreSQL độc lập",
            "Đo thời gian phục hồi RTO dưới 5 phút và xác minh đủ toàn bộ 22 bảng dữ liệu.",
            "IN_PROGRESS", "HIGH", "khoa", "tuan", 1.0, -8, False,  # DUE IN 24h!
        ),
        (
            "t_p5_04", "p_cicd", None,
            "Thiết lập giám sát tài nguyên container & cảnh báo RAM/CPU qua Telegram",
            "Theo dõi ngưỡng CPU > 85%, RAM > 80% và trạng thái healthcheck của homix_backend, homix_postgres, homix_redis.",
            "IN_PROGRESS", "HIGH", "tuan", "khang", -1.0, -15, True,  # OVERDUE!
        ),
        (
            "t_p5_05", "p_cicd", None,
            "Tối ưu thời gian build Docker multi-stage cho Next.js 16 & Spring Boot 3.4",
            "Tận dụng layer cache Gradle và npm ci giúp rút ngắn thời gian deploy từ 6 phút xuống dưới 2 phút.",
            "DONE", "MEDIUM", "minh", "tuan", -6, -21, True,
        ),
        (
            "t_p5_06", "p_cicd", None,
            "Cấu hình giới hạn dung lượng log Docker (json-file max-size 50m)",
            "Tránh tình trạng file log container phình to gây đầy ổ đĩa máy chủ production.",
            "TODO", "MEDIUM", "tuan", "khang", 5.0, -6, False,
        ),
        (
            "t_p5_07", "p_cicd", None,
            "Xây dựng quy trình triển khai không gián đoạn (Zero-Downtime Rolling Update)",
            "Đảm bảo người dùng đang mở bảng Kanban không bị mất phiên khi cập nhật bản vá mới.",
            "TODO", "HIGH", "minh", "khang", 11.0, -4, False,
        ),

        # === P6: Kiểm Toán Bảo Mật & Tuân Thủ OWASP 2026 (7 tasks: 5 root + 2 subtasks) ===
        (
            "t_p6_01", "p_security", None,
            "Kích hoạt chế độ JWT Token Blacklist Fail-Closed trên Redis Production",
            "Thu hồi ngay token sau khi đăng xuất và từ chối yêu cầu nếu dịch vụ kiểm tra blacklist gặp sự cố.",
            "DONE", "URGENT", "minh", "khang", -10, -24, True,
        ),
        (
            "t_p6_02", "p_security", None,
            "Kiểm thử chống tấn công IDOR & leo thang đặc quyền giữa các Workspace",
            "Xác minh mọi API Workspace, Project, Task, Comment và File đều chặn truy cập chéo tenant.",
            "DONE", "URGENT", "anh", "khang", -6, -21, True,
        ),
        (
            "t_p6_03", "p_security", None,
            "Rà soát giới hạn tốc độ (Rate Limiting) cho API đăng nhập & AI Worker",
            "Chống brute-force mật khẩu và ngăn lạm dụng lệnh gọi OpenRouter AI gây quá tải ngân sách.",
            "IN_PROGRESS", "HIGH", "tuan", "khang", 1.5, -12, False,
        ),
        (
            "t_p6_03_s1", "p_security", "t_p6_03",
            "Kiểm thử tải 200 yêu cầu/phút vào /api/auth/login xác nhận trả HTTP 429",
            "Đảm bảo IP thật từ header X-Forwarded-For của Nginx được nhận diện chính xác.",
            "DONE", "HIGH", "anh", "tuan", -2, -10, True,
        ),
        (
            "t_p6_03_s2", "p_security", "t_p6_03",
            "Cập nhật ngưỡng rate-limit riêng cho endpoint tạo báo cáo AI",
            "Giới hạn mỗi dự án tối đa 1 tác vụ báo cáo AI chạy đồng thời và 5 lần/giờ.",
            "IN_PROGRESS", "MEDIUM", "minh", "tuan", 1.5, -7, False,
        ),
        (
            "t_p6_04", "p_security", None,
            "Kiểm tra cấu hình Security Headers trên Nginx (HSTS, CSP, X-Frame-Options)",
            "Đạt điểm A+ trên kiểm tra bảo mật trình duyệt cho tên miền homix.kamy.space.",
            "TODO", "MEDIUM", "tuan", "khang", 6.0, -5, False,
        ),
        (
            "t_p6_05", "p_security", None,
            "Tổng hợp Báo cáo Kiểm toán Bảo mật định kỳ Quý 4/2026",
            "Hoàn thiện báo cáo đánh giá rủi ro OWASP Top 10 phục vụ hồ sơ cung cấp cho khách hàng Enterprise.",
            "TODO", "HIGH", "khang", "khang", 8.0, -3, False,
        ),

        # === P7: Chiến Dịch Ra Mắt Homix v2.0 Q4/2026 (8 tasks: 6 root + 2 subtasks) ===
        (
            "t_p7_01", "p_launch", None,
            "Hoàn thiện nội dung trang Landing Page giới thiệu Homix v2.0 & bảng giá",
            "Trình bày rõ lợi ích 3 gói FREE / PRO / ENTERPRISE cùng bộ câu hỏi thường gặp cho doanh nghiệp.",
            "DONE", "HIGH", "thao", "khang", -9, -26, True,
        ),
        (
            "t_p7_02", "p_launch", None,
            "Sản xuất bộ ảnh chụp màn hình & video demo 3 phút quy trình Kanban + AI",
            "Quay trực tiếp luồng kéo thả Kanban, phân rã AI Subtasks, AI Báo cáo tiến độ và thanh toán VNPay.",
            "IN_PROGRESS", "URGENT", "linh", "thao", -0.8, -14, True,  # OVERDUE!
        ),
        (
            "t_p7_02_s1", "p_launch", "t_p7_02",
            "Viết kịch bản lời thoại và phân cảnh chi tiết 6 tính năng trọng tâm",
            "Nhấn mạnh tốc độ đồng bộ thời gian thực và khả năng quản trị phân quyền theo vai trò.",
            "DONE", "MEDIUM", "nhi", "thao", -4, -13, True,
        ),
        (
            "t_p7_02_s2", "p_launch", "t_p7_02",
            "Dựng video phụ đề tiếng Việt & xuất định dạng 1080p chuẩn thuyết trình",
            "Chèn hiệu ứng làm nổi bật các nút thao tác và âm thanh nền nhẹ nhàng.",
            "IN_PROGRESS", "HIGH", "linh", "thao", 0.8, -8, False,  # DUE TODAY!
        ),
        (
            "t_p7_03", "p_launch", None,
            "Triển khai chiến dịch Email Marketing gửi mã ưu đãi HOMIX2026 (-20%)",
            "Phân nhóm danh sách khách hàng tiềm năng đã dùng bản thử nghiệm và theo dõi tỷ lệ chuyển đổi.",
            "IN_PROGRESS", "HIGH", "thao", "khang", 2.0, -10, False,
        ),
        (
            "t_p7_04", "p_launch", None,
            "Viết chuỗi 5 bài blog chuyên sâu về quản trị dự án Agile kết hợp AI",
            "Tối ưu từ khóa SEO cho nhóm quản lý dự án phần mềm và trưởng nhóm kỹ thuật tại Việt Nam.",
            "IN_PROGRESS", "MEDIUM", "nhi", "thao", 4.0, -11, False,
        ),
        (
            "t_p7_05", "p_launch", None,
            "Thiết lập phễu đo lường chuyển đổi đăng ký mới & nâng cấp gói PRO",
            "Theo dõi tỷ lệ chuyển đổi từ trang bảng giá đến bước thanh toán thành công hàng tuần.",
            "TODO", "MEDIUM", "vy", "thao", 7.0, -5, False,
        ),
        (
            "t_p7_06", "p_launch", None,
            "Chuẩn bị bộ tài liệu bán hàng (Sales Deck) cho khối khách hàng doanh nghiệp",
            "Bao gồm sơ đồ kiến trúc bảo mật, mô hình triển khai riêng và bảng cam kết SLA.",
            "TODO", "HIGH", "thao", "khang", 9.0, -4, False,
        ),

        # === P8: Hội Thảo Trực Tuyến Quản Trị Dự Án AI (5 tasks — COMPLETED) ===
        (
            "t_p8_01", "p_webinar", None,
            "Chốt chủ đề hội thảo & mời 2 diễn giả chuyên gia quản trị sản phẩm",
            "Xác nhận lịch diễn giả và thống nhất khung nội dung chia sẻ thực chiến 90 phút.",
            "DONE", "HIGH", "thao", "khang", -20, -34, True,
        ),
        (
            "t_p8_02", "p_webinar", None,
            "Thiết kế bộ ấn phẩm truyền thông đăng ký sự kiện trên LinkedIn & Facebook",
            "Đạt mục tiêu hơn 400 lượt đăng ký trước ngày diễn ra hội thảo.",
            "DONE", "MEDIUM", "linh", "thao", -16, -31, True,
        ),
        (
            "t_p8_03", "p_webinar", None,
            "Tổng duyệt kỹ thuật đường truyền, slide và phần demo trực tiếp Homix",
            "Kiểm tra âm thanh, chia sẻ màn hình và chuẩn bị phương án dự phòng mạng.",
            "DONE", "HIGH", "khang", "thao", -12, -25, True,
        ),
        (
            "t_p8_04", "p_webinar", None,
            "Gửi video ghi hình & tài liệu slide cho 352 người tham dự sau sự kiện",
            "Kèm liên kết dùng thử Homix v2.0 miễn phí và khảo sát mức độ hài lòng.",
            "DONE", "MEDIUM", "nhi", "thao", -9, -20, True,
        ),
        (
            "t_p8_05", "p_webinar", None,
            "Tổng hợp báo cáo ROI & bàn giao 48 khách hàng tiềm năng cho đội Enterprise",
            "Phân loại 12 doanh nghiệp có nhu cầu triển khai trên 100 tài khoản để ưu tiên tư vấn.",
            "DONE", "HIGH", "thao", "khang", -7, -18, True,
        ),

        # === P9: Triển Khai Homix cho Tập Đoàn Minh Long (8 tasks: 6 root + 2 subtasks) ===
        (
            "t_p9_01", "p_minhlong", None,
            "Khảo sát quy trình quản lý dự án & sơ đồ phân quyền 8 phòng ban Minh Long",
            "Làm việc trực tiếp với Ban CNTT Minh Long để ánh xạ vai trò Quản đốc, Trưởng phòng và Chuyên viên vào RBAC Homix.",
            "DONE", "HIGH", "vy", "hung", -14, -23, True,
        ),
        (
            "t_p9_02", "p_minhlong", None,
            "Thiết kế kiến trúc triển khai Private Cloud & đồng bộ dữ liệu an toàn",
            "Đề xuất cấu hình máy chủ PostgreSQL, Redis, MinIO riêng và cơ chế sao lưu hàng ngày cho Tập đoàn Minh Long.",
            "DONE", "URGENT", "khang", "hung", -8, -20, True,
        ),
        (
            "t_p9_03", "p_minhlong", None,
            "Di trú 1.200 công việc hiện hữu từ bảng tính Excel & Trello sang Homix",
            "Viết công cụ chuyển đổi dữ liệu tự động, giữ nguyên lịch sử hạn chót, người phụ trách và tệp đính kèm.",
            "IN_PROGRESS", "HIGH", "khang", "hung", 1.5, -13, False,  # DUE IN 36h!
        ),
        (
            "t_p9_03_s1", "p_minhlong", "t_p9_03",
            "Chuẩn hóa dữ liệu nguồn 4 phòng ban khối Sản xuất & Chuỗi cung ứng",
            "Loại bỏ bản ghi trùng lặp và ánh xạ email nhân viên Minh Long vào danh sách tài khoản.",
            "DONE", "HIGH", "vy", "khang", -3, -11, True,
        ),
        (
            "t_p9_03_s2", "p_minhlong", "t_p9_03",
            "Chạy thử nghiệm nạp dữ liệu trên môi trường UAT & đối chiếu số lượng",
            "Xác minh 100% đầu mục công việc khớp số liệu với biên bản nghiệm thu trung gian.",
            "IN_PROGRESS", "HIGH", "minh", "khang", 1.0, -7, False,  # DUE IN 24h!
        ),
        (
            "t_p9_04", "p_minhlong", None,
            "Cấu hình máy chủ UAT & kiểm thử chịu tải 250 người dùng đồng thời",
            "Đảm bảo độ trễ phản hồi API p95 dưới 180ms khi cả 8 phòng ban cùng họp giao ban sáng thứ Hai.",
            "IN_PROGRESS", "HIGH", "tuan", "hung", 3.0, -10, False,
        ),
        (
            "t_p9_05", "p_minhlong", None,
            "Tổ chức 2 buổi đào tạo sử dụng cho 40 trưởng nhóm & quản trị viên Minh Long",
            "Hướng dẫn tạo Workspace, phân quyền tùy chỉnh, quản lý kho tài liệu và đọc báo cáo AI.",
            "TODO", "MEDIUM", "hung", "hung", 8.0, -6, False,
        ),
        (
            "t_p9_06", "p_minhlong", None,
            "Nghiệm thu giai đoạn 1 & ký biên bản bàn giao vận hành chính thức (Go-Live)",
            "Hoàn tất hồ sơ bàn giao tài khoản quản trị và kích hoạt kênh hỗ trợ SLA 24/7.",
            "TODO", "URGENT", "hung", "hung", 14.0, -5, False,
        ),

        # === P10: Tích Hợp SSO & ERP cho Ngân Hàng Phương Đông (4 tasks — Khang has PENDING invite!) ===
        (
            "t_p10_01", "p_phuongdong", None,
            "Thu thập đặc tả kỹ thuật OAuth2 / OIDC từ trung tâm định danh Ngân Hàng",
            "Làm rõ bộ claims JWT, thời hạn phiên đăng nhập và chính sách thu hồi token theo chuẩn ngân hàng.",
            "DONE", "HIGH", "vy", "hung", -4, -11, True,
        ),
        (
            "t_p10_02", "p_phuongdong", None,
            "Thiết kế luồng đồng bộ hai chiều tiến độ dự án với phân hệ ERP nội bộ",
            "Xác định bảng ánh xạ mã dự án, phòng ban và tần suất đồng bộ webhook định kỳ.",
            "IN_PROGRESS", "HIGH", "minh", "hung", 4.0, -8, False,
        ),
        (
            "t_p10_03", "p_phuongdong", None,
            "Dựng môi trường sandbox Keycloak mô phỏng hệ thống SSO của khách hàng",
            "Phục vụ kiểm thử luồng đăng nhập một lần và tự động gán vai trò theo nhóm AD.",
            "TODO", "MEDIUM", "tuan", "hung", 7.0, -6, False,
        ),
        (
            "t_p10_04", "p_phuongdong", None,
            "Đánh giá an toàn thông tin & lập phương án mã hóa kết nối VPN Site-to-Site",
            "Chuẩn bị tài liệu trình hội đồng thẩm định bảo mật của Ngân Hàng Phương Đông.",
            "TODO", "HIGH", "hung", "hung", 12.0, -4, False,
        ),
    ]

    T: dict[str, str] = {}
    pos_counter: dict[tuple[str, str], float] = {}
    for tkey, pkey, parent_key, title, desc, status, priority, assignee, creator, due_days, cr_days, reminded in tasks_spec:
        tid = det_uuid(f"task:{tkey}")
        T[tkey] = tid
        parent_id = T[parent_key] if parent_key else None
        key_bucket = (pkey, status)
        pos_counter[key_bucket] = pos_counter.get(key_bucket, 0.0) + 1000.0
        position = pos_counter[key_bucket]

        cr_ts = ts(days_offset=cr_days)
        up_ts = ts(days_offset=max(cr_days + 2, -0.5))
        due_ts = ts(days_offset=due_days)

        sql.append(
            f"INSERT INTO tasks (id, title, description, status, priority, position, due_date, "
            f"assignee_id, creator_id, project_id, parent_task_id, reminded, version, created_at, updated_at) "
            f"VALUES ({sql_uuid(tid)}, {sql_str(title)}, {sql_str(desc)}, {sql_str(status)}, {sql_str(priority)}, "
            f"{position}, {sql_ts(due_ts)}, {sql_uuid(U[assignee])}, {sql_uuid(U[creator])}, "
            f"{sql_uuid(P[pkey])}, {sql_uuid(parent_id)}, {sql_bool(reminded)}, 1, {sql_ts(cr_ts)}, {sql_ts(up_ts)}) "
            f"ON CONFLICT (id) DO NOTHING;"
        )

    # -------------------------------------------------------------------------
    # G. THREADED COMMENTS & COMMENT LIKES
    # -------------------------------------------------------------------------
    # (ckey, tkey, author, parent_ckey, reply_to_user, content, days_offset, liked_by_list)
    comments_spec = [
        # P1 flagship discussions
        (
            "c_01", "t_p1_05", "vy", None, None,
            "Em đã chốt xong file mẫu Excel KPI và đẩy lên thư mục Tài liệu dự án. Anh Khang xem giúp phần công thức tô màu task quá hạn đã đúng chuẩn báo cáo tuần chưa ạ?",
            -3.2, ["khang", "minh", "anh"],
        ),
        (
            "c_02", "t_p1_05", "khang", "c_01", "vy",
            "Anh xem rồi Vy nhé, bố cục rất rõ ràng! Mình bổ sung thêm 1 cột phân nhóm theo độ ưu tiên URGENT/HIGH để lúc demo lọc nhanh hơn là chuẩn luôn.",
            -2.8, ["vy", "duc"],
        ),
        (
            "c_03", "t_p1_05", "anh", "c_01", "khang",
            "Em đang test xuất PDF tiếng Việt có dấu trên Chrome và Edge, còn 1 lỗi nhỏ khi tên công việc dài quá 2 dòng sẽ hoàn tất trong chiều nay ạ.",
            -0.5, ["khang", "vy"],
        ),
        (
            "c_04", "t_p1_07", "minh", None, None,
            "Mình đã rà lại toàn bộ SecurityService: bước kiểm tra thành viên active chạy đầu tiên, tiếp theo mới xét Workspace ADMIN, member override rồi mới tới custom role.",
            -2.5, ["khang", "tuan", "anh"],
        ),
        (
            "c_05", "t_p1_07", "khang_dev", "c_04", "minh",
            "Em vừa test bằng tài khoản phụ với override TASK_DELETE = false trong Workspace Homix Core, backend chặn 403 chuẩn xác rồi anh Minh!",
            -1.2, ["minh", "khang"],
        ),
        (
            "c_06", "t_p1_06", "duc", None, None,
            "Quick Filters trên Header 2 tầng đã hỗ trợ kết hợp lọc 'Việc của tôi' + 'Quá hạn' mà không làm giật thanh cuộn Kanban. Mọi người dùng thử và góp ý thêm nhé!",
            -1.8, ["khang", "linh", "vy"],
        ),
        (
            "c_07", "t_p1_06", "linh", "c_06", "duc",
            "Màu badge đếm số bộ lọc đang bật nhìn nổi bật và đồng bộ ở cả Light lẫn Dark Mode rồi Đức ơi!",
            -1.4, ["duc", "khang"],
        ),
        (
            "c_08", "t_p1_02", "khang", None, None,
            "Đã hoàn tất nâng cấp AI Report chạy nền qua Redis + WebSocket. Từ giờ bấm tạo báo cáo xong chuyển sang dự án khác vẫn nhận chuông thông báo khi AI phân tích xong.",
            -3.5, ["minh", "duc", "anh", "linh", "vy"],
        ),
        (
            "c_09", "t_p1_09", "anh", None, None,
            "Bộ kịch bản E2E đã pass 28/30 case. Còn 2 case liên quan đến thông báo rời dự án và phê duyệt xóa dự án 2 bước em sẽ chốt nốt trước 17h hôm nay.",
            -0.3, ["khang", "minh"],
        ),
        (
            "c_10", "t_p1_13", "khang", None, None,
            "Cả team gửi giúp mình các điểm nổi bật nhất của module phụ trách để tổng hợp vào Release Notes v2.0 trước ngày 24/12 nhé.",
            -1.0, ["minh", "linh", "duc", "tuan"],
        ),
        # P2 payment discussions
        (
            "c_11", "t_p2_01", "khang", None, None,
            "PayPal Checkout trên production đã xác thực giao dịch gói PRO năm (159.000 VNĐ) thành công, tự động gia hạn đến 22/12/2027.",
            -0.2, ["minh", "anh", "duc"],
        ),
        (
            "c_12", "t_p2_04", "khoa", None, None,
            "Em đã viết xong query lọc đơn PENDING quá 24h. Do hôm qua kẹt hỗ trợ hotfix bên Hạ tầng nên phần unit test hơi trễ 1 ngày, em và Lan Anh đang chốt nốt ạ.",
            -0.6, ["minh", "khang"],
        ),
        (
            "c_13", "t_p2_04", "minh", "c_12", "khoa",
            "Ok Khoa, nhớ đảm bảo job không đụng vào các đơn vừa khởi tạo dưới 30 phút để tránh người dùng đang quét QR bị hủy nhầm nhé.",
            -0.4, ["khoa", "anh"],
        ),
        # P4 deletion request discussion
        (
            "c_14", "t_p4_04", "minh", None, None,
            "Toàn bộ Webhook v1 đã ngưng lưu lượng và log đã được sao lưu đầy đủ. Mình đã gửi yêu cầu xóa dự án theo quy trình 2 bước, nhờ Khang vào Workspace phê duyệt giúp nhé.",
            -0.9, ["khang", "khoa"],
        ),
        # P5 & P6 infra/security discussions
        (
            "c_15", "t_p5_03", "tuan", None, None,
            "Bản sao lưu pg_dump sáng nay chạy hết 3 giây, dung lượng ổn định. Chiều nay mình cùng Khoa diễn tập restore thử sang container riêng để đo RTO.",
            -0.7, ["khang", "khoa"],
        ),
        (
            "c_16", "t_p5_04", "tuan", None, None,
            "Cảnh báo RAM/CPU đã kết nối xong vào nhóm vận hành, chỉ còn tinh chỉnh ngưỡng chống gửi thông báo lặp khi CPU tăng đột biến ngắn dưới 30 giây.",
            -0.8, ["khang", "minh"],
        ),
        (
            "c_17", "t_p6_03", "anh", None, None,
            "Kết quả test tải xác nhận /api/auth/login chặn HTTP 429 đúng sau ngưỡng quy định khi đi qua Nginx reverse proxy.",
            -1.9, ["tuan", "minh", "khang"],
        ),
        # P7 marketing discussions
        (
            "c_18", "t_p7_02", "linh", None, None,
            "Mình đã quay xong 4 phân cảnh đầu (Kanban, RBAC, AI Subtasks, AI Report). Đang dựng nốt cảnh thanh toán VNPay và chèn phụ đề, tối nay sẽ up bản final lên thư mục dự án.",
            -0.5, ["thao", "khang", "nhi"],
        ),
        (
            "c_19", "t_p7_02", "thao", "c_18", "linh",
            "Tuyệt vời Linh ơi! Có file video là bên mình đẩy luôn chiến dịch email mã HOMIX2026 vào sáng mai cho kịp sóng.",
            -0.3, ["linh", "khang"],
        ),
        # P9 enterprise Minh Long discussions
        (
            "c_20", "t_p9_03", "vy", None, None,
            "Em đã chuẩn hóa xong toàn bộ 1.200 dòng công việc từ 4 phòng ban Minh Long và loại 37 dòng trùng. Anh Khang với anh Minh có thể chạy script nạp lên UAT rồi ạ.",
            -2.1, ["khang", "hung", "minh"],
        ),
        (
            "c_21", "t_p9_03", "khang", "c_20", "vy",
            "Cảm ơn Vy nhé! Mình đã chạy thử batch đầu tiên 400 task lên UAT, dữ liệu hạn chót và người phụ trách khớp 100%. Mai mình cùng anh Minh chạy nốt phần còn lại.",
            -1.1, ["hung", "vy", "minh"],
        ),
        (
            "c_22", "t_p9_04", "hung", None, None,
            "Phía Ban CNTT Minh Long đánh giá rất cao tốc độ phản hồi bản UAT tuần này. Cả đội giữ nhịp để đầu tháng 1/2027 Go-Live đúng tiến độ nhé!",
            -0.9, ["khang", "tuan", "vy", "minh"],
        ),
    ]

    C: dict[str, str] = {}
    for ckey, tkey, author, parent_ckey, reply_user, content, days_off, liked_by in comments_spec:
        cid = det_uuid(f"comment:{ckey}")
        C[ckey] = cid
        parent_cid = C[parent_ckey] if parent_ckey else None
        reply_uid = U[reply_user] if reply_user else None
        c_ts = ts(days_offset=days_off)
        sql.append(
            f"INSERT INTO comments (id, content, user_id, task_id, parent_comment_id, reply_to_user_id, created_at, updated_at) "
            f"VALUES ({sql_uuid(cid)}, {sql_str(content)}, {sql_uuid(U[author])}, {sql_uuid(T[tkey])}, "
            f"{sql_uuid(parent_cid)}, {sql_uuid(reply_uid)}, {sql_ts(c_ts)}, {sql_ts(c_ts)}) "
            f"ON CONFLICT (id) DO NOTHING;"
        )
        for liker in liked_by:
            sql.append(
                f"INSERT INTO comment_likes (comment_id, liked_user_id) "
                f"VALUES ({sql_uuid(cid)}, {sql_uuid(U[liker])}) ON CONFLICT DO NOTHING;"
            )

    # -------------------------------------------------------------------------
    # H. TASK LOGS (RICH AUDIT HISTORY FOR ANALYTICS & AI REPORT)
    # -------------------------------------------------------------------------
    # (lkey, tkey, ukey, action_type, old_val, new_val, days_offset)
    task_logs_spec = [
        ("l_01", "t_p1_01", "khang", "CREATE", None, "TODO", -34.0),
        ("l_02", "t_p1_01", "minh", "UPDATE_STATUS", "TODO", "IN_PROGRESS", -28.0),
        ("l_03", "t_p1_01", "minh", "UPDATE_STATUS", "IN_PROGRESS", "DONE", -11.0),
        ("l_04", "t_p1_02", "khang", "CREATE", None, "TODO", -22.0),
        ("l_05", "t_p1_02", "khang", "AI_SUBTASKS_GEN", None, "Đã tạo 2 công việc con bằng AI", -21.0),
        ("l_06", "t_p1_02", "khang", "UPDATE_STATUS", "TODO", "IN_PROGRESS", -18.0),
        ("l_07", "t_p1_02", "khang", "UPDATE_STATUS", "IN_PROGRESS", "DONE", -4.2),
        ("l_08", "t_p1_02", "khang", "ADD_COMMENT", None, "Đã hoàn tất nâng cấp AI Report chạy nền", -3.5),
        ("l_09", "t_p1_03", "minh", "UPDATE_STATUS", "IN_PROGRESS", "DONE", -7.5),
        ("l_10", "t_p1_04", "duc", "UPDATE_STATUS", "IN_PROGRESS", "DONE", -5.2),
        ("l_11", "t_p1_05", "khang", "CREATE", None, "TODO", -14.0),
        ("l_12", "t_p1_05", "khang", "AI_SUBTASKS_GEN", None, "Đã phân rã 2 công việc con xuất Excel & PDF", -13.5),
        ("l_13", "t_p1_05", "khang", "UPDATE_STATUS", "TODO", "IN_PROGRESS", -10.0),
        ("l_14", "t_p1_05_s1", "vy", "UPDATE_STATUS", "IN_PROGRESS", "DONE", -3.3),
        ("l_15", "t_p1_05", "vy", "ADD_COMMENT", None, "Đã chốt file mẫu Excel KPI", -3.2),
        ("l_16", "t_p1_05", "khang", "ADD_COMMENT", None, "Phản hồi góp ý thêm cột độ ưu tiên", -2.8),
        ("l_17", "t_p1_06", "khang", "UPDATE_ASSIGNEE", "linh", "duc", -11.0),
        ("l_18", "t_p1_06", "duc", "UPDATE_STATUS", "TODO", "IN_PROGRESS", -8.0),
        ("l_19", "t_p1_07", "khang", "CREATE", None, "TODO", -16.0),
        ("l_20", "t_p1_07", "minh", "UPDATE_STATUS", "TODO", "IN_PROGRESS", -12.0),
        ("l_21", "t_p1_07_s1", "minh", "UPDATE_ASSIGNEE", "anh", "khang_dev", -8.5),
        ("l_22", "t_p1_08", "tuan", "UPDATE_STATUS", "IN_PROGRESS", "DONE", -3.1),
        ("l_23", "t_p1_09", "anh", "UPDATE_STATUS", "TODO", "IN_PROGRESS", -5.0),
        ("l_24", "t_p1_09", "anh", "ADD_COMMENT", None, "Bộ kịch bản E2E đã pass 28/30 case", -0.3),
        ("l_25", "t_p1_13", "khang", "CREATE", None, "TODO", -4.0),
        # P2
        ("l_26", "t_p2_01", "khang", "UPDATE_STATUS", "IN_PROGRESS", "DONE", -5.0),
        ("l_27", "t_p2_02", "minh", "UPDATE_STATUS", "IN_PROGRESS", "DONE", -8.0),
        ("l_28", "t_p2_03", "khang", "UPDATE_STATUS", "IN_PROGRESS", "DONE", -2.0),
        ("l_29", "t_p2_04", "minh", "CREATE", None, "TODO", -11.0),
        ("l_30", "t_p2_04", "khoa", "UPDATE_STATUS", "TODO", "IN_PROGRESS", -8.0),
        ("l_31", "t_p2_04_s1", "khoa", "UPDATE_STATUS", "IN_PROGRESS", "DONE", -2.2),
        ("l_32", "t_p2_05", "duc", "UPDATE_STATUS", "TODO", "IN_PROGRESS", -5.5),
        # P3 & P4
        ("l_33", "t_p3_06", "linh", "UPDATE_STATUS", "IN_PROGRESS", "DONE", -8.1),
        ("l_34", "t_p4_03", "khoa", "UPDATE_STATUS", "IN_PROGRESS", "DONE", -5.4),
        ("l_35", "t_p4_04", "minh", "UPDATE_STATUS", "TODO", "IN_PROGRESS", -1.0),
        # P5 & P6
        ("l_36", "t_p5_01", "tuan", "UPDATE_STATUS", "IN_PROGRESS", "DONE", -12.0),
        ("l_37", "t_p5_02", "tuan", "UPDATE_STATUS", "IN_PROGRESS", "DONE", -9.0),
        ("l_38", "t_p5_03", "khang", "AI_SUBTASKS_GEN", None, "AI đề xuất 2 bước sao lưu & diễn tập phục hồi", -13.0),
        ("l_39", "t_p5_03_s1", "tuan", "UPDATE_STATUS", "IN_PROGRESS", "DONE", -2.0),
        ("l_40", "t_p5_04", "tuan", "UPDATE_STATUS", "TODO", "IN_PROGRESS", -9.0),
        ("l_41", "t_p5_05", "minh", "UPDATE_STATUS", "IN_PROGRESS", "DONE", -6.0),
        ("l_42", "t_p6_01", "minh", "UPDATE_STATUS", "IN_PROGRESS", "DONE", -10.0),
        ("l_43", "t_p6_02", "anh", "UPDATE_STATUS", "IN_PROGRESS", "DONE", -6.0),
        ("l_44", "t_p6_03", "tuan", "UPDATE_STATUS", "TODO", "IN_PROGRESS", -7.0),
        ("l_45", "t_p6_03_s1", "anh", "UPDATE_STATUS", "IN_PROGRESS", "DONE", -2.0),
        # P7 & P8
        ("l_46", "t_p7_01", "thao", "UPDATE_STATUS", "IN_PROGRESS", "DONE", -9.0),
        ("l_47", "t_p7_02", "thao", "AI_SUBTASKS_GEN", None, "AI tạo 2 đầu việc kịch bản & dựng video", -13.5),
        ("l_48", "t_p7_02_s1", "nhi", "UPDATE_STATUS", "IN_PROGRESS", "DONE", -4.0),
        ("l_49", "t_p7_03", "thao", "UPDATE_STATUS", "TODO", "IN_PROGRESS", -6.0),
        ("l_50", "t_p8_05", "thao", "UPDATE_STATUS", "IN_PROGRESS", "DONE", -7.0),
        # P9 & P10
        ("l_51", "t_p9_01", "vy", "UPDATE_STATUS", "IN_PROGRESS", "DONE", -14.0),
        ("l_52", "t_p9_02", "khang", "UPDATE_STATUS", "IN_PROGRESS", "DONE", -8.0),
        ("l_53", "t_p9_03", "hung", "UPDATE_ASSIGNEE", "minh", "khang", -12.0),
        ("l_54", "t_p9_03", "khang", "UPDATE_STATUS", "TODO", "IN_PROGRESS", -9.0),
        ("l_55", "t_p9_03_s1", "vy", "UPDATE_STATUS", "IN_PROGRESS", "DONE", -3.0),
        ("l_56", "t_p9_04", "tuan", "UPDATE_STATUS", "TODO", "IN_PROGRESS", -6.0),
        ("l_57", "t_p10_01", "vy", "UPDATE_STATUS", "IN_PROGRESS", "DONE", -4.0),
        ("l_58", "t_p10_02", "minh", "UPDATE_STATUS", "TODO", "IN_PROGRESS", -5.0),
    ]

    for lkey, tkey, ukey, action, old_v, new_v, days_off in task_logs_spec:
        lid = det_uuid(f"task_log:{lkey}")
        l_ts = ts(days_offset=days_off)
        sql.append(
            f"INSERT INTO task_logs (id, task_id, user_id, action_type, old_value, new_value, created_at) "
            f"VALUES ({sql_uuid(lid)}, {sql_uuid(T[tkey])}, {sql_uuid(U[ukey])}, {sql_str(action)}, "
            f"{sql_str(old_v)}, {sql_str(new_v)}, {sql_ts(l_ts)}) "
            f"ON CONFLICT (id) DO NOTHING;"
        )

    # -------------------------------------------------------------------------
    # I. WORKSPACE & PROJECT CHAT MESSAGES
    # -------------------------------------------------------------------------
    # (mkey, target_type, target_key, sender, content, days_offset)
    chat_spec = [
        # WS1 Core Chat
        ("m_01", "WORKSPACE", "ws_core", "khang", "Chào cả team, tuần này mình tập trung chốt toàn bộ hạng mục Release Q4/2026 cho Homix v2.0 nhé!", -4.0),
        ("m_02", "WORKSPACE", "ws_core", "minh", "Backend đã xong AI Report chạy nền và thanh toán PayPal/VNPay. Hiện đang chốt nốt phần kiểm thử RBAC 12 quyền.", -3.6),
        ("m_03", "WORKSPACE", "ws_core", "linh", "Bộ UI/UX Token v4 đã bàn giao xong 100%, Đức cũng vừa hoàn thiện Quick Filters trên Kanban Header rồi đó mọi người.", -2.5),
        ("m_04", "WORKSPACE", "ws_core", "anh", "Em đã đẩy báo cáo test E2E lên thư mục dự án, còn 2 task nhỏ sẽ xanh hết trong chiều nay ạ.", -0.8),
        ("m_05", "WORKSPACE", "ws_core", "khang", "Tuyệt vời! Chiều nay 16h30 mình họp nhanh 15 phút rà soát kịch bản demo sản phẩm luôn nhé cả nhà.", -0.2),

        # P1 Project Chat
        ("m_06", "PROJECT", "p_homix_v2", "khang", "Mọi người nhớ cập nhật tiến độ thẻ Kanban trước khi mình bấm chạy AI Báo cáo tiến độ tổng hợp cuối ngày nhé!", -1.5),
        ("m_07", "PROJECT", "p_homix_v2", "duc", "Đã kéo xong thẻ List View sang DONE rồi anh Khang, đang chốt nốt bộ lọc Quá hạn trên Header.", -1.1),
        ("m_08", "PROJECT", "p_homix_v2", "vy", "File mẫu xuất báo cáo Excel KPI em để trong thư mục Tài liệu phân tích rồi ạ.", -0.9),
        ("m_09", "PROJECT", "p_homix_v2", "minh", "Mình vừa đẩy đề xuất xóa dự án Webhook Legacy cũ, Khang rảnh vào Workspace duyệt giúp để bảng dự án gọn hơn nha.", -0.4),

        # P2 Payment Chat
        ("m_10", "PROJECT", "p_payment", "khang", "Vừa test thanh toán thật gói PRO Annual bằng PayPal trên https://homix.kamy.space thành công mượt mà!", -0.3),
        ("m_11", "PROJECT", "p_payment", "khoa", "Quá đỉnh anh ơi! Em đang chốt nốt job dọn các đơn PENDING quá 24h với Lan Anh rồi bàn giao luôn.", -0.2),

        # WS2 Infra Chat
        ("m_12", "WORKSPACE", "ws_infra", "tuan", "Cập nhật hạ tầng sáng 22/12: 5 container (nginx, frontend, backend, postgres, redis, minio) đều healthy, uptime ổn định.", -0.5),
        ("m_13", "WORKSPACE", "ws_infra", "khang", "Cảm ơn Tuấn, nhớ hoàn tất diễn tập restore PostgreSQL trong hôm nay để kịp đưa số liệu RTO vào báo cáo bảo mật nhé.", -0.3),
        ("m_14", "PROJECT", "p_cicd", "khoa", "Em đã tạo xong container test restore, chiều nay 14h em với anh Tuấn chạy đo thời gian khôi phục luôn ạ.", -0.2),

        # WS3 Growth Chat
        ("m_15", "WORKSPACE", "ws_growth", "thao", "Hội thảo tuần trước chốt được 352 người tham dự và 48 lead chất lượng, đã chuyển sang cho anh Hưng bên Enterprise!", -3.0),
        ("m_16", "WORKSPACE", "ws_growth", "nhi", "Em đã soạn xong 3/5 bài blog SEO về Agile + AI, bản nháp em up trong thư mục Nội dung rồi chị Thảo duyệt giúp em nhé.", -1.2),
        ("m_17", "WORKSPACE", "ws_growth", "khang", "Video demo của Linh xong là mình gửi ngay chiến dịch email mã HOMIX2026 để kéo người dùng trải nghiệm bản v2.0 nhé Thảo!", -0.4),
        ("m_18", "PROJECT", "p_launch", "linh", "Tối nay 20h mình xuất bản render video 1080p và up thẳng lên thư mục dự án luôn nha.", -0.2),

        # WS4 Enterprise Chat
        ("m_19", "WORKSPACE", "ws_ent", "hung", "Chào cả team triển khai! Dự án Tập đoàn Minh Long đang chạy UAT rất tốt, cảm ơn Khang và Vy đã xử lý dữ liệu di trú cực nhanh.", -2.0),
        ("m_20", "WORKSPACE", "ws_ent", "khang", "Cảm ơn anh Hưng! Batch 1 trên UAT Minh Long khớp 100%, mai em với anh Minh đẩy nốt batch cuối ạ.", -1.0),
        ("m_21", "WORKSPACE", "ws_ent", "hung", "À Khang ơi, anh vừa gửi lời mời Khang tham gia dự án mới của Ngân Hàng Phương Đông (tích hợp SSO & ERP), Khang vào chuông thông báo bấm Đồng ý giúp anh nhé!", -0.15),
        ("m_22", "PROJECT", "p_minhlong", "tuan", "Server UAT Minh Long đã chạy stress test 250 user đồng thời, p95 đạt 142ms (tốt hơn cam kết 180ms).", -0.6),
        ("m_23", "PROJECT", "p_minhlong", "vy", "Tuyệt vời anh Tuấn! Em ghi nhận thông số này vào biên bản nghiệm thu giai đoạn 1 luôn ạ.", -0.4),
    ]

    for mkey, ttype, tkey, sender, content, days_off in chat_spec:
        mid = det_uuid(f"chat:{mkey}")
        target_id = W[tkey] if ttype == "WORKSPACE" else P[tkey]
        m_ts = ts(days_offset=days_off)
        sql.append(
            f"INSERT INTO chat_messages (id, sender_id, target_id, target_type, content, created_at) "
            f"VALUES ({sql_uuid(mid)}, {sql_uuid(U[sender])}, {sql_uuid(target_id)}, {sql_str(ttype)}, "
            f"{sql_str(content)}, {sql_ts(m_ts)}) "
            f"ON CONFLICT (id) DO NOTHING;"
        )

    # -------------------------------------------------------------------------
    # J. LIVE DEMO HOOKS: INVITATIONS, LEAVE REQUEST, DELETION REQUEST, NOTIFICATIONS
    # -------------------------------------------------------------------------
    # 1. PENDING Project Invitation: hung.le invites pdkhangpc1304 to P10 (Ngân Hàng Phương Đông)
    inv_p10_id = det_uuid("invitation:hung_invites_khang_p10")
    sql.append(
        f"INSERT INTO invitations (id, target_type, target_id, inviter_id, invitee_id, role, type, status, created_at, updated_at) "
        f"VALUES ({sql_uuid(inv_p10_id)}, 'PROJECT', {sql_uuid(P['p_phuongdong'])}, "
        f"{sql_uuid(U['hung'])}, {sql_uuid(U['khang'])}, 'MEMBER', 'INVITATION', 'PENDING', "
        f"{sql_ts(ts(hours_offset=-3))}, {sql_ts(ts(hours_offset=-3))}) "
        f"ON CONFLICT (id) DO NOTHING;"
    )

    # 2. PENDING Leave Request: khoa.do requests to leave P2 (Cổng Thanh Toán VNPay & PayPal v2)
    # Khang (WS1 Admin) receives LEAVE_REQUEST notification and can Approve/Reject live!
    leave_p2_id = det_uuid("invitation:khoa_leave_p2")
    sql.append(
        f"INSERT INTO invitations (id, target_type, target_id, inviter_id, invitee_id, role, type, status, created_at, updated_at) "
        f"VALUES ({sql_uuid(leave_p2_id)}, 'PROJECT', {sql_uuid(P['p_payment'])}, "
        f"{sql_uuid(U['khoa'])}, {sql_uuid(U['khoa'])}, 'MEMBER', 'LEAVE_REQUEST', 'PENDING', "
        f"{sql_ts(ts(hours_offset=-5))}, {sql_ts(ts(hours_offset=-5))}) "
        f"ON CONFLICT (id) DO NOTHING;"
    )

    # 3. Historical ACCEPTED invitation (for realism)
    inv_hist_id = det_uuid("invitation:khang_invites_anh_ws_core")
    sql.append(
        f"INSERT INTO invitations (id, target_type, target_id, inviter_id, invitee_id, role, type, status, created_at, updated_at) "
        f"VALUES ({sql_uuid(inv_hist_id)}, 'WORKSPACE', {sql_uuid(W['ws_core'])}, "
        f"{sql_uuid(U['khang'])}, {sql_uuid(U['anh'])}, 'MEMBER', 'INVITATION', 'ACCEPTED', "
        f"{sql_ts(ts(days_offset=-30))}, {sql_ts(ts(days_offset=-29.5))}) "
        f"ON CONFLICT (id) DO NOTHING;"
    )

    # 4. PENDING Project Deletion Request (2-step approval):
    # minh.tran (Project ADMIN of P4, NOT WS1 Admin) requests deletion of P4 (Webhook Legacy)
    del_req_id = det_uuid("proj_del_req:p_legacy_webhook")
    sql.append(
        f"INSERT INTO project_deletion_requests (id, project_id, requester_id, reason, status, created_at) "
        f"VALUES ({sql_uuid(del_req_id)}, {sql_uuid(P['p_legacy_webhook'])}, {sql_uuid(U['minh'])}, "
        f"{sql_str('Toàn bộ endpoint Webhook v1 đã ngừng sử dụng và chuyển sang STOMP v2.0. Nhật ký kiểm thử đã được sao lưu đầy đủ lên kho tài liệu, đề xuất phê duyệt xóa dự án thử nghiệm để tối ưu danh sách Workspace.')}, "
        f"'PENDING', {sql_ts(ts(hours_offset=-18))}) "
        f"ON CONFLICT (id) DO NOTHING;"
    )

    # 5. Notifications (focus on pdkhangpc1304 so notification bell is rich & actionable!)
    notifications_spec = [
        # Unread actionable notifications for Khang
        (
            "n_01", "khang", "Lời mời tham gia Dự án",
            'Lê Hoàng Hưng đã mời bạn tham gia Dự án "Tích Hợp SSO & ERP cho Ngân Hàng Phương Đông" với vai trò MEMBER.',
            False, "INVITATION", inv_p10_id, P["p_phuongdong"], None, None, -0.12,
        ),
        (
            "n_02", "khang", "Yêu cầu rời Dự án",
            'Đỗ Đăng Khoa (khoa.do@homix.vn) đã gửi yêu cầu rời khỏi Dự án "Cổng Thanh Toán VNPay & PayPal v2". Vui lòng xem xét phê duyệt.',
            False, "LEAVE_REQUEST", leave_p2_id, P["p_payment"], None, None, -0.20,
        ),
        (
            "n_03", "khang", "Yêu cầu phê duyệt xóa Dự án (2 bước)",
            'Trần Quang Minh đã gửi yêu cầu xóa dự án "Phân Hệ Thử Nghiệm Tích Hợp Webhook Legacy" trong Workspace "Homix Core — Phát Triển Sản Phẩm".',
            False, "WORKSPACE", None, P["p_legacy_webhook"], None, None, -0.75,
        ),
        (
            "n_04", "khang", "⏰ Công việc sắp đến hạn (trong 24 giờ)",
            'Công việc "Hoàn thiện tài liệu phát hành Release Notes v2.0 & kịch bản bảo vệ" và "Di trú 1.200 công việc Tập Đoàn Minh Long" sắp đến hạn hoàn thành.',
            False, "DEADLINE", None, P["p_homix_v2"], T["t_p1_13"], None, -0.30,
        ),
        (
            "n_05", "khang", "Hoàng Lan Anh đã phản hồi bình luận của bạn",
            'Hoàng Lan Anh đã bình luận trong "Tích hợp trình xuất báo cáo Excel & PDF tiến độ dự án theo bộ lọc": Đang test xuất PDF tiếng Việt có dấu...',
            False, "COMMENT", None, P["p_homix_v2"], T["t_p1_05"], C["c_03"], -0.45,
        ),
        (
            "n_06", "khang", "Lê Hoàng Hưng đã giao công việc mới cho bạn",
            'Bạn được giao phụ trách "Di trú 1.200 công việc hiện hữu từ bảng tính Excel & Trello sang Homix" trong dự án Tập Đoàn Minh Long.',
            True, "ASSIGNMENT", None, P["p_minhlong"], T["t_p9_03"], None, -2.0,
        ),
        (
            "n_07", "khang", "AI Auto-Subtasks đã hoàn tất phân rã",
            'Trợ lý AI đã tạo thành công 2 công việc con cho "Tích hợp trình xuất báo cáo Excel & PDF tiến độ dự án theo bộ lọc".',
            True, "ASSIGNMENT", None, P["p_homix_v2"], T["t_p1_05"], None, -4.0,
        ),
        (
            "n_08", "khang", "Bùi Quốc Tuấn đã tải tài liệu mới lên kho lưu trữ",
            'Tài liệu "Checklist_Bao_Mat_OWASP_Homix_2026.pdf" đã được cập nhật trong Workspace "Vận Hành Hạ Tầng Cloud & An Ninh".',
            True, "WORKSPACE", None, P["p_security"], None, None, -3.0,
        ),
        # A few notifications for pdkhang.dev@gmail.com too
        (
            "n_09", "khang_dev", "Trần Quang Minh đã giao công việc cho bạn",
            'Bạn được giao phụ trách "Viết kiểm thử tích hợp SecurityService cho 12 tổ hợp quyền ưu tiên".',
            False, "ASSIGNMENT", None, P["p_homix_v2"], T["t_p1_07_s1"], None, -1.0,
        ),
        (
            "n_10", "khang_dev", "Bạn đã được thêm vào Workspace",
            'Khang Duy đã thêm bạn vào Workspace "Vận Hành Hạ Tầng Cloud & An Ninh" với vai trò VIEWER (Chỉ xem).',
            True, "WORKSPACE", None, None, None, None, -5.0,
        ),
    ]

    for nkey, ukey, title, content, is_read, ntype, inv_id, pid, tid, cid, days_off in notifications_spec:
        nid = det_uuid(f"notification:{nkey}")
        n_ts = ts(days_offset=days_off)
        sql.append(
            f"INSERT INTO notifications (id, user_id, title, content, is_read, type, invitation_id, project_id, task_id, comment_id, created_at) "
            f"VALUES ({sql_uuid(nid)}, {sql_uuid(U[ukey])}, {sql_str(title)}, {sql_str(content)}, {sql_bool(is_read)}, "
            f"{sql_str(ntype)}, {sql_uuid(inv_id)}, {sql_uuid(pid)}, {sql_uuid(tid)}, {sql_uuid(cid)}, {sql_ts(n_ts)}) "
            f"ON CONFLICT (id) DO NOTHING;"
        )

    # -------------------------------------------------------------------------
    # K. REAL FOLDERS & REAL FILES (MINIO S3 + WORKSPACE/PROJECT/TASK TABLES)
    # -------------------------------------------------------------------------
    def register_doc(slug: str, filename: str, content_type: str, raw_bytes: bytes) -> tuple[str, int]:
        obj_key = f"documents/demo_{slug}_{filename}"
        minio_objects.append({
            "key": obj_key,
            "content_type": content_type,
            "data": raw_bytes,
            "size": len(raw_bytes),
        })
        # Stored URL matches MinioService.extractSafeDocumentKey() & refreshPresignedUrlIfNeeded()
        return f"http://minio:9000/smartmanager/{obj_key}", len(raw_bytes)

    # Workspace Folders
    ws_folders = [
        ("wf_core_arch", "ws_core", None, "Kiến Trúc & Đặc Tả Hệ Thống", "khang"),
        ("wf_core_proc", "ws_core", None, "Quy Trình & Tài Liệu Onboarding", "minh"),
        ("wf_infra_sec", "ws_infra", None, "Vận Hành & Bảo Mật Production", "tuan"),
        ("wf_growth_mkt", "ws_growth", None, "Chiến Dịch & Nội Dung Q4/2026", "thao"),
        ("wf_ent_tpl", "ws_ent", None, "Hồ Sơ Mẫu Khách Hàng Enterprise", "hung"),
    ]
    WF: dict[str, str] = {}
    for fkey, wkey, parent_fkey, fname, creator in ws_folders:
        fid = det_uuid(f"ws_folder:{fkey}")
        WF[fkey] = fid
        sql.append(
            f"INSERT INTO workspace_folders (id, name, workspace_id, parent_id, created_by, created_at) "
            f"VALUES ({sql_uuid(fid)}, {sql_str(fname)}, {sql_uuid(W[wkey])}, "
            f"{sql_uuid(WF[parent_fkey] if parent_fkey else None)}, {sql_uuid(U[creator])}, {sql_ts(ts(days_offset=-25))}) "
            f"ON CONFLICT (id) DO NOTHING;"
        )

    # Workspace Files (real valid PDF/DOCX/XLSX!)
    ws_files_spec = [
        (
            "wfile_arch", "ws_core", "wf_core_arch", "khang",
            "Dac_Ta_Kien_Truc_Homix_v2.0.pdf", "application/pdf",
            make_pdf_bytes(
                "DAC TA KIEN TRUC HE THONG HOMIX v2.0",
                "Khoi Phat Trien San Pham | Tac gia: Khang Duy & Tran Quang Minh",
                [
                    ("1. Tong quan kien truc", [
                        "- Frontend: Next.js 16 (App Router, Tailwind CSS, SockJS/STOMP WebSocket).",
                        "- Backend: Spring Boot 3.4 / Java 21, Spring Security JWT + RBAC 12 quyen.",
                        "- Data Layer: PostgreSQL 15 (22 bang chuan 3NF), Redis 7 (AI Queue & Token Blacklist).",
                        "- Object Storage: MinIO S3 (Private documents voi Rewrite Presigned URL).",
                    ]),
                    ("2. Tinh nang noi bat ban phat hanh Q4/2026", [
                        "- Bang Kanban thoi gian thuc voi Fractional Positioning va Optimistic Locking.",
                        "- Tro ly AI chay nen: phan ra Subtask tu dong & Bao cao tien do du an.",
                        "- Cong thanh toan tu dong VNPay IPN, PayPal Checkout & quan ly goi PRO/ENTERPRISE.",
                    ]),
                ],
            ),
            -20,
        ),
        (
            "wfile_rbac", "ws_core", "wf_core_proc", "minh",
            "Ma_Tran_Phan_Quyen_RBAC_12_Quyen.xlsx",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            make_xlsx_bytes(
                "RBAC Matrix",
                [
                    ["Mã Quyền", "Mô Tả Nghiệp Vụ", "Workspace ADMIN", "Tech Lead", "Product Designer", "QA & Kiểm Thử", "VIEWER"],
                    ["WORKSPACE_VIEW", "Xem không gian làm việc", "Có", "Có", "Có", "Có", "Có"],
                    ["WORKSPACE_MEMBER_INVITE", "Mời thành viên mới", "Có", "Có", "Không", "Không", "Không"],
                    ["PROJECT_VIEW", "Xem danh sách & chi tiết dự án", "Có", "Có", "Có", "Có", "Có"],
                    ["PROJECT_CREATE", "Tạo dự án mới", "Có", "Có", "Không", "Không", "Không"],
                    ["PROJECT_UPDATE", "Cập nhật thông tin dự án", "Có", "Có", "Không", "Không", "Không"],
                    ["PROJECT_DELETE", "Xóa dự án trực tiếp", "Có", "Quy trình 2 bước", "Không", "Không", "Không"],
                    ["TASK_VIEW", "Xem công việc & bảng Kanban", "Có", "Có", "Có", "Có", "Có"],
                    ["TASK_CREATE", "Tạo công việc & subtask", "Có", "Có", "Có", "Có", "Không"],
                    ["TASK_EDIT", "Chỉnh sửa & kéo thả trạng thái", "Có", "Có", "Có", "Có", "Không"],
                    ["TASK_DELETE", "Xóa công việc", "Có", "Có", "Không", "Không", "Không"],
                    ["TASK_COMMENT_CREATE", "Bình luận & trả lời thảo luận", "Có", "Có", "Có", "Có", "Không"],
                    ["TASK_COMMENT_DELETE", "Xóa bình luận vi phạm", "Có", "Có", "Không", "Không", "Không"],
                ],
            ),
            -16,
        ),
        (
            "wfile_owasp", "ws_infra", "wf_infra_sec", "tuan",
            "Checklist_Bao_Mat_OWASP_Homix_2026.pdf", "application/pdf",
            make_pdf_bytes(
                "CHECKLIST KIEM TOAN BAO MAT OWASP 2026",
                "Khoi Van Hanh Ha Tang Cloud & An Ninh | Bui Quoc Tuan",
                [
                    ("1. Kiem soat xac thuc & phien dang nhap", [
                        "[DAT] JWT HS256 secret >= 256-bit, thu hoi token bang Redis Blacklist Fail-Closed.",
                        "[DAT] Rate Limiting chong brute-force tren /api/auth/login va /api/auth/register.",
                        "[DAT] Chanh lech quyen IDOR bang @PreAuthorize tren 100% REST & STOMP endpoint.",
                    ]),
                    ("2. Bao mat luu tru & thanh toan", [
                        "[DAT] MinIO documents/ o che do Private, cap Presigned URL co thoi han 60 phut.",
                        "[DAT] Kiem tra magic bytes file anh upload, chan extension nguy hiem (.exe, .sh, .svg).",
                        "[DAT] Xac thuc chu ky HMAC-SHA512 VNPay IPN va PayPal Capture tren may chu.",
                    ]),
                ],
            ),
            -6,
        ),
        (
            "wfile_mkt_plan", "ws_growth", "wf_growth_mkt", "thao",
            "Ke_Hoach_Ra_Mat_Homix_v2_Q4_2026.docx",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            make_docx_bytes(
                "KẾ HOẠCH RA MẮT SẢN PHẨM HOMIX v2.0 — QUÝ 4/2026",
                "Phòng Kinh Doanh & Growth Marketing | Phụ trách: Phạm Thu Thảo",
                [
                    ("1. Mục tiêu chiến dịch", [
                        "• Đạt 1.500 tài khoản đăng ký trải nghiệm mới trong 30 ngày đầu ra mắt.",
                        "• Chuyển đổi tối thiểu 12% người dùng hoạt động lên gói PRO (159.000đ/năm với mã HOMIX2026).",
                        "• Ký mới 03 hợp đồng triển khai gói ENTERPRISE từ tệp khách hàng Hội thảo AI.",
                    ]),
                    ("2. Lịch trình triển khai chính", [
                        "• Tuần 1 (15/12 - 21/12): Hoàn thiện Landing Page, quay video demo 3 phút & chuỗi bài SEO.",
                        "• Tuần 2 (22/12 - 28/12): Gửi Email Marketing mã ưu đãi HOMIX2026 (-20%) và mở đăng ký tư vấn.",
                        "• Tuần 3 (29/12 - 05/01): Tổng hợp số liệu phễu chuyển đổi và tối ưu chiến dịch tái tiếp thị.",
                    ]),
                ],
            ),
            -12,
        ),
        (
            "wfile_ent_contract", "ws_ent", "wf_ent_tpl", "hung",
            "Mau_Hop_Dong_SLA_Enterprise_Homix.docx",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            make_docx_bytes(
                "MẪU HỢP ĐỒNG TRIỂN KHAI & CAM KẾT SLA GÓI ENTERPRISE",
                "Khối Triển Khai Khách Hàng Enterprise | Lê Hoàng Hưng",
                [
                    ("Điều 1. Phạm vi dịch vụ", [
                        "• Cung cấp bản quyền sử dụng nền tảng Homix Smart Task Manager v2.0 không giới hạn Workspace và Dự án.",
                        "• Hỗ trợ triển khai Private Cloud / On-Premise, tích hợp SSO OAuth2/OIDC và di trú dữ liệu ban đầu.",
                    ]),
                    ("Điều 2. Cam kết mức độ sẵn sàng (SLA)", [
                        "• Thời gian hoạt động cam kết (Uptime): >= 99.9% hàng tháng.",
                        "• Thời gian phản hồi sự cố mức Khẩn cấp (P1): tối đa 30 phút 24/7.",
                        "• Sao lưu dữ liệu tự động hàng ngày với mục tiêu khôi phục (RTO) dưới 15 phút.",
                    ]),
                ],
            ),
            -18,
        ),
    ]

    for wf_key, wkey, folder_key, uploader, fname, ctype, raw_bytes, days_off in ws_files_spec:
        fid = det_uuid(f"ws_file:{wf_key}")
        url, size = register_doc(wf_key, fname, ctype, raw_bytes)
        sql.append(
            f"INSERT INTO workspace_files (id, name, url, size, type, workspace_id, folder_id, uploader_id, uploaded_at) "
            f"VALUES ({sql_uuid(fid)}, {sql_str(fname)}, {sql_str(url)}, {size}, {sql_str(ctype)}, "
            f"{sql_uuid(W[wkey])}, {sql_uuid(WF[folder_key])}, {sql_uuid(U[uploader])}, {sql_ts(ts(days_offset=days_off))}) "
            f"ON CONFLICT (id) DO NOTHING;"
        )

    # Project Folders
    proj_folders = [
        ("pf_p1_docs", "p_homix_v2", None, "Tài Liệu Phân Tích & KPI", "vy"),
        ("pf_p1_qa", "p_homix_v2", None, "Báo Cáo Kiểm Thử E2E", "anh"),
        ("pf_p2_pay", "p_payment", None, "Đặc Tả Tích Hợp Cổng Thanh Toán", "minh"),
        ("pf_p5_ops", "p_cicd", None, "Runbook Vận Hành & Sao Lưu", "tuan"),
        ("pf_p9_ml", "p_minhlong", None, "Hồ Sơ Triển Khai Tập Đoàn Minh Long", "hung"),
    ]
    PF: dict[str, str] = {}
    for pfkey, pkey, parent_pf, fname, creator in proj_folders:
        pfid = det_uuid(f"proj_folder:{pfkey}")
        PF[pfkey] = pfid
        sql.append(
            f"INSERT INTO project_folders (id, name, project_id, parent_id, created_by, created_at) "
            f"VALUES ({sql_uuid(pfid)}, {sql_str(fname)}, {sql_uuid(P[pkey])}, "
            f"{sql_uuid(PF[parent_pf] if parent_pf else None)}, {sql_uuid(U[creator])}, {sql_ts(ts(days_offset=-15))}) "
            f"ON CONFLICT (id) DO NOTHING;"
        )

    # Project Files
    proj_files_spec = [
        (
            "pfile_kpi", "p_homix_v2", "pf_p1_docs", "vy",
            "Bang_Theo_Doi_KPI_Sprint_Q4_2026.xlsx",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            make_xlsx_bytes(
                "KPI Sprint Q4",
                [
                    ["Mã Hạng Mục", "Tính Năng Trọng Tâm", "Người Phụ Trách", "Ưu Tiên", "Tiến Độ (%)", "Trạng Thái"],
                    ["HMX-01", "Kanban WebSocket Thời Gian Thực", "Trần Quang Minh", "HIGH", 100, "DONE"],
                    ["HMX-02", "AI Báo Cáo Tiến Độ Chạy Nền", "Khang Duy", "HIGH", 100, "DONE"],
                    ["HMX-03", "Xuất Báo Cáo Excel & PDF", "Khang Duy", "URGENT", 75, "IN_PROGRESS"],
                    ["HMX-04", "Quick Filters 2-Tier Header", "Võ Anh Đức", "HIGH", 85, "IN_PROGRESS"],
                    ["HMX-05", "Phân Quyền RBAC 12 Quyền", "Trần Quang Minh", "URGENT", 80, "IN_PROGRESS"],
                    ["HMX-06", "Kiểm Thử Hồi Quy E2E", "Hoàng Lan Anh", "HIGH", 93, "IN_PROGRESS"],
                ],
            ),
            -3,
        ),
        (
            "pfile_e2e", "p_homix_v2", "pf_p1_qa", "anh",
            "Bao_Cao_Kiem_Thu_E2E_Homix_v2.0.pdf", "application/pdf",
            make_pdf_bytes(
                "BAO CAO KIEM THU E2E HOMIX v2.0 (RC1)",
                "QA & Automation Lead: Hoang Lan Anh | Ngay lap: 22/12/2026",
                [
                    ("1. Tong hop ket qua kiem thu", [
                        "- Tong so kich ban kiem thu tu dong: 30 test cases.",
                        "- Dat (PASS): 28/30 (93.3%) | Dang xu ly: 2/30 (6.7%) | Loi nghiem trong: 0.",
                    ]),
                    ("2. Cac luong nghiep vu da xac minh", [
                        "[PASS] Dang nhap JWT, dang xuat thu hoi token & khoa truy cap trai phep.",
                        "[PASS] Keo tha Kanban, tao Subtask bang AI va chay AI Bao cao tien do nen.",
                        "[PASS] Thanh toan PayPal/VNPay, nang cap goi PRO va huy tu dong gia han.",
                        "[IN_PROGRESS] Xac minh thong bao duyet xoa du an 2 buoc & roi du an.",
                    ]),
                ],
            ),
            -1,
        ),
        (
            "pfile_vnpay", "p_payment", "pf_p2_pay", "minh",
            "Dac_Ta_Tich_Hop_VNPay_PayPal_v2.pdf", "application/pdf",
            make_pdf_bytes(
                "DAC TA TICH HOP CONG THANH TOAN VNPAY & PAYPAL",
                "Du an Cong Thanh Toan v2 | Tran Quang Minh",
                [
                    ("1. Bang gia goi dich vu (VND)", [
                        "- PRO Monthly: 199,000 VND | PRO Annual: 159,000 VND.",
                        "- ENTERPRISE Monthly: 499,000 VND | ENTERPRISE Annual: 399,000 VND.",
                        "- Ma uu dai HOMIX2026: Giam 20% gia tri don hang.",
                    ]),
                    ("2. Quy trinh bao mat giao dich", [
                        "- VNPay IPN kiem tra chu ky HMAC-SHA512 va doi chieu so tien vnp_Amount.",
                        "- PayPal xac thuc Capture server-to-server voi PayPal REST API v2.",
                    ]),
                ],
            ),
            -9,
        ),
        (
            "pfile_runbook", "p_cicd", "pf_p5_ops", "tuan",
            "Runbook_Sao_Luu_Phuc_Hoi_Postgres.txt", "text/plain",
            (
                "HOMIX PRODUCTION RUNBOOK — SAO LƯU & PHỤC HỒI POSTGRESQL 15\n"
                "===========================================================\n"
                "Cập nhật: 22/12/2026 | Phụ trách: Bùi Quốc Tuấn (SRE)\n\n"
                "1. Lệnh sao lưu thủ công trước khi bảo trì:\n"
                "   docker exec homix_postgres pg_dump -U $POSTGRES_USER -d $POSTGRES_DB > backup_$(date +%Y%m%d_%H%M).sql\n\n"
                "2. Lệnh kiểm tra sức khỏe toàn bộ stack:\n"
                "   docker compose -f docker-compose.prod.yml ps\n\n"
                "3. Chỉ tiêu phục hồi:\n"
                "   - RPO mục tiêu: <= 24 giờ\n"
                "   - RTO mục tiêu: <= 5 phút\n"
            ).encode("utf-8"),
            -4,
        ),
        (
            "pfile_minhlong", "p_minhlong", "pf_p9_ml", "vy",
            "Bang_Anh_Xa_Du_Lieu_Di_Tru_Minh_Long.csv", "text/csv",
            (
                "Phong_Ban,So_Du_An,So_Cong_Viec,So_Nhan_Su,Trang_Thai_UAT\n"
                "Ban Cong Nghe Thong Tin,3,310,35,DA_XAC_MINH\n"
                "Khoi San Xuat,4,420,90,DA_XAC_MINH\n"
                "Chuoi Cung Ung & Kho,2,265,65,DANG_NAP_BATCH_2\n"
                "Kinh Doanh & Dai Ly,2,205,60,DANG_NAP_BATCH_2\n"
            ).encode("utf-8"),
            -3,
        ),
    ]

    for pf_key, pkey, folder_key, uploader, fname, ctype, raw_bytes, days_off in proj_files_spec:
        fid = det_uuid(f"proj_file:{pf_key}")
        url, size = register_doc(pf_key, fname, ctype, raw_bytes)
        sql.append(
            f"INSERT INTO project_files (id, name, url, size, type, project_id, folder_id, uploader_id, uploaded_at) "
            f"VALUES ({sql_uuid(fid)}, {sql_str(fname)}, {sql_str(url)}, {size}, {sql_str(ctype)}, "
            f"{sql_uuid(P[pkey])}, {sql_uuid(PF[folder_key])}, {sql_uuid(U[uploader])}, {sql_ts(ts(days_offset=days_off))}) "
            f"ON CONFLICT (id) DO NOTHING;"
        )

    # Task Files (attached directly to key tasks)
    task_files_spec = [
        (
            "tfile_export_tpl", "t_p1_05", "vy",
            "Mau_Xuat_Bao_Cao_Tien_Do_Tuan.xlsx",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            make_xlsx_bytes(
                "Bao Cao Tuan",
                [
                    ["STT", "Công Việc", "Phụ Trách", "Hạn Chót", "Ưu Tiên", "Trạng Thái"],
                    [1, "Hoàn thiện bộ lọc Quick Filters", "Võ Anh Đức", "2026-12-23", "HIGH", "IN_PROGRESS"],
                    [2, "Tinh chỉnh RBAC 12 quyền", "Trần Quang Minh", "2026-12-20", "URGENT", "IN_PROGRESS"],
                    [3, "AI Báo cáo tiến độ chạy nền", "Khang Duy", "2026-12-18", "HIGH", "DONE"],
                ],
            ),
            -3,
        ),
        (
            "tfile_rbac_json", "t_p1_07", "minh",
            "cau_hinh_quyen_rbac_mau.json", "application/json",
            json.dumps({
                "workspace": "Homix Core — Phát Triển Sản Phẩm",
                "roles": {
                    "Tech Lead": ["WORKSPACE_VIEW", "PROJECT_CREATE", "TASK_DELETE", "WORKSPACE_MEMBER_INVITE"],
                    "Product Designer": ["WORKSPACE_VIEW", "PROJECT_VIEW", "TASK_CREATE", "TASK_EDIT"],
                    "QA & Kiểm Thử": ["WORKSPACE_VIEW", "PROJECT_VIEW", "TASK_CREATE", "TASK_EDIT"],
                },
                "memberOverrides": [
                    {"email": "pdkhang.dev@gmail.com", "permission": "TASK_DELETE", "isAllowed": False},
                    {"email": "duc.vo@homix.vn", "permission": "TASK_DELETE", "isAllowed": True},
                ],
            }, ensure_ascii=False, indent=2).encode("utf-8"),
            -2,
        ),
        (
            "tfile_minhlong_arch", "t_p9_02", "khang",
            "De_Xuat_Kien_Truc_Private_Cloud_Minh_Long.pdf", "application/pdf",
            make_pdf_bytes(
                "DE XUAT KIEN TRUC PRIVATE CLOUD - TAP DOAN MINH LONG",
                "Nguoi thuc hien: Khang Duy | Du an Enterprise 250 nhan su",
                [
                    ("1. Cau hinh may chu de xuat", [
                        "- App Node: 8 vCPU, 16GB RAM (Spring Boot 3.4 + Next.js 16 + Nginx).",
                        "- DB & Cache: PostgreSQL 15 SSD NVMe + Redis 7 (AOF persistence).",
                        "- Object Storage: MinIO 500GB luu tru tai lieu noi bo 8 phong ban.",
                    ]),
                    ("2. Ket qua thu tai UAT", [
                        "- 250 nguoi dung dong thoi: do tre API p95 = 142ms (dat muc tieu < 180ms).",
                    ]),
                ],
            ),
            -8,
        ),
    ]

    for tf_key, tkey, uploader, fname, ctype, raw_bytes, days_off in task_files_spec:
        fid = det_uuid(f"task_file:{tf_key}")
        url, size = register_doc(tf_key, fname, ctype, raw_bytes)
        sql.append(
            f"INSERT INTO task_files (id, name, url, size, type, task_id, uploader_id, uploaded_at) "
            f"VALUES ({sql_uuid(fid)}, {sql_str(fname)}, {sql_str(url)}, {size}, {sql_str(ctype)}, "
            f"{sql_uuid(T[tkey])}, {sql_uuid(U[uploader])}, {sql_ts(ts(days_offset=days_off))}) "
            f"ON CONFLICT (id) DO NOTHING;"
        )

    # -------------------------------------------------------------------------
    # L. REALISTIC PAYMENT ORDERS FOR NEW PAID USERS (PRESERVING EXISTING 6 ORDERS!)
    # -------------------------------------------------------------------------
    # Pricing from PaymentService.java:
    # PRO: monthly 199000, annual 159000 | ENTERPRISE: monthly 499000, annual 399000
    # Voucher HOMIX2026 = 20% discount
    payment_orders_spec = [
        ("po_01", "hung", "ENTERPRISE", "annual", 399000, "VNPAY", "COMPLETED", "HOMIX_DEMO_2026_ENT01", None, -37),
        ("po_02", "minh", "PRO", "annual", 159000, "VNPAY", "COMPLETED", "HOMIX_DEMO_2026_PRO01", None, -45),
        ("po_03", "linh", "PRO", "annual", 127200, "PAYPAL", "COMPLETED", "HOMIX_DEMO_2026_PRO02", "HOMIX2026", -31),
        ("po_04", "thao", "PRO", "annual", 127200, "MOMO", "COMPLETED", "HOMIX_DEMO_2026_PRO03", "HOMIX2026", -24),
        ("po_05", "anh", "PRO", "annual", 159000, "VNPAY", "COMPLETED", "HOMIX_DEMO_2026_PRO04", None, -15),
        ("po_06", "hung", "ENTERPRISE", "monthly", 499000, "CREDIT_CARD", "COMPLETED", "HOMIX_DEMO_2026_ENT02", None, -62),
        ("po_07", "minh", "PRO", "monthly", 199000, "MOMO", "COMPLETED", "HOMIX_DEMO_2026_PRO05", None, -72),
        ("po_08", "duc", "PRO", "monthly", 199000, "VNPAY", "CANCELLED", "HOMIX_DEMO_2026_CAN01", None, -12),
        ("po_09", "khoa", "PRO", "annual", 159000, "PAYPAL", "FAILED", "HOMIX_DEMO_2026_FLD01", None, -6),
    ]

    for po_key, ukey, plan, cycle, amount, method, status, tx_id, voucher, days_off in payment_orders_spec:
        poid = det_uuid(f"payment_order:{po_key}")
        po_ts = ts(days_offset=days_off)
        sql.append(
            f"INSERT INTO payment_orders (id, user_id, plan_type, billing_cycle, amount, currency, "
            f"payment_method, status, transaction_id, payment_url, qr_code_url, voucher_code, created_at, updated_at) "
            f"VALUES ({sql_uuid(poid)}, {sql_uuid(U[ukey])}, {sql_str(plan)}, {sql_str(cycle)}, {amount}, 'VND', "
            f"{sql_str(method)}, {sql_str(status)}, {sql_str(tx_id)}, NULL, NULL, {sql_str(voucher)}, "
            f"{sql_ts(po_ts)}, {sql_ts(po_ts)}) "
            f"ON CONFLICT (transaction_id) DO NOTHING;"
        )

    return sql, minio_objects


# =============================================================================
# 6. CLI ENTRYPOINT
# =============================================================================

def main() -> int:
    parser = argparse.ArgumentParser(description="Seed realistic production demo data for Homix v2.0")
    parser.add_argument("--apply", action="store_true", help="Upload MinIO files and apply SQL to PostgreSQL")
    parser.add_argument("--dry-run", action="store_true", help="Preview summary without modifying DB or MinIO")
    parser.add_argument("--pg-container", default="homix_postgres", help="PostgreSQL container name")
    parser.add_argument("--minio-container", default="homix_minio", help="MinIO container name")
    parser.add_argument("--bucket", default="smartmanager", help="MinIO bucket name")
    args = parser.parse_args()

    if not args.apply and not args.dry_run:
        args.dry_run = True

    pg_env = get_container_env(args.pg_container)
    pg_user = pg_env.get("POSTGRES_USER", "admin")
    pg_db = pg_env.get("POSTGRES_DB", "smart_task_db")

    existing = fetch_existing_prod_users(args.pg_container, pg_user, pg_db)
    if PRIMARY_EMAIL not in existing:
        print(f"ERROR: Primary user {PRIMARY_EMAIL} not found in {args.pg_container}!", file=sys.stderr)
        return 1
    if SECONDARY_EMAIL not in existing:
        print(f"ERROR: Secondary user {SECONDARY_EMAIL} not found in {args.pg_container}!", file=sys.stderr)
        return 1

    primary_uid = existing[PRIMARY_EMAIL]
    secondary_uid = existing[SECONDARY_EMAIL]
    excluded_uid = existing.get(EXCLUDED_ADMIN_EMAIL)

    print(f"Resolved existing users:")
    print(f"  - Primary  : {PRIMARY_EMAIL} -> {primary_uid}")
    print(f"  - Secondary: {SECONDARY_EMAIL} -> {secondary_uid}")
    if excluded_uid:
        print(f"  - Excluded : {EXCLUDED_ADMIN_EMAIL} -> {excluded_uid} (strictly isolated as System Admin)")

    sql_stmts, minio_objects = build_dataset(primary_uid, secondary_uid)

    # Hard safety guard: verify excluded admin UUID never appears in any generated SQL
    full_sql = "BEGIN;\n" + "\n".join(sql_stmts) + "\nCOMMIT;\n"
    if excluded_uid and excluded_uid.lower() in full_sql.lower():
        print("FATAL SAFETY VIOLATION: Excluded admin UUID appeared in generated SQL!", file=sys.stderr)
        return 2
    if EXCLUDED_ADMIN_EMAIL.lower() in full_sql.lower():
        print("FATAL SAFETY VIOLATION: Excluded admin email appeared in generated SQL!", file=sys.stderr)
        return 2

    print(f"Prepared {len(sql_stmts)} idempotent SQL statements and {len(minio_objects)} real MinIO documents.")

    if args.dry_run:
        print("\n[DRY-RUN] Documents that would be uploaded to MinIO:")
        for obj in minio_objects:
            print(f"  - {obj['key']} ({obj['size']} bytes, {obj['content_type']})")
        print("\n[DRY-RUN] No changes were applied. Pass --apply to execute.")
        return 0

    # 1. Upload real files to MinIO first
    minio_env = get_container_env(args.minio_container)
    minio_access = minio_env.get("MINIO_ROOT_USER") or minio_env.get("MINIO_ACCESS_KEY")
    minio_secret = minio_env.get("MINIO_ROOT_PASSWORD") or minio_env.get("MINIO_SECRET_KEY")
    if not minio_access or not minio_secret:
        print(f"ERROR: Could not read MinIO credentials from {args.minio_container}", file=sys.stderr)
        return 1

    minio_ip = get_container_ip(args.minio_container)
    print(f"\nUploading {len(minio_objects)} documents to MinIO ({minio_ip}:9000/{args.bucket})...")
    for obj in minio_objects:
        s3_put_object(
            endpoint_host=minio_ip,
            endpoint_port=9000,
            bucket=args.bucket,
            object_key=obj["key"],
            payload=obj["data"],
            content_type=obj["content_type"],
            access_key=minio_access,
            secret_key=minio_secret,
        )
        print(f"  [OK] {obj['key']} ({obj['size']} bytes)")

    # 2. Execute atomic SQL transaction in PostgreSQL
    print(f"\nApplying {len(sql_stmts)} SQL statements to {args.pg_container}/{pg_db}...")
    run_cmd([
        "docker", "exec", "-i", args.pg_container,
        "psql", "-U", pg_user, "-d", pg_db, "-v", "ON_ERROR_STOP=1",
    ], stdin_data=full_sql)
    print("  [OK] SQL transaction committed cleanly.")

    # 3. Verification summary
    verify_sql = """
SELECT table_name,
       (xpath('/row/cnt/text()', query_to_xml(format('SELECT count(*) AS cnt FROM %I.%I', table_schema, table_name), false, true, '')))[1]::text::int AS row_count
FROM information_schema.tables
WHERE table_schema = 'public'
ORDER BY table_name;
"""
    print("\nPost-seed production table row counts:")
    print(run_cmd([
        "docker", "exec", "-i", args.pg_container,
        "psql", "-U", pg_user, "-d", pg_db,
    ], stdin_data=verify_sql))

    if excluded_uid:
        check_admin_sql = f"""
SELECT
  (SELECT count(*) FROM workspaces WHERE owner_id = '{excluded_uid}'::uuid) AS owned_ws,
  (SELECT count(*) FROM workspace_members WHERE user_id = '{excluded_uid}'::uuid) AS ws_mem,
  (SELECT count(*) FROM project_members WHERE user_id = '{excluded_uid}'::uuid) AS proj_mem,
  (SELECT count(*) FROM tasks WHERE assignee_id = '{excluded_uid}'::uuid OR creator_id = '{excluded_uid}'::uuid) AS tasks_ref,
  (SELECT count(*) FROM chat_messages WHERE sender_id = '{excluded_uid}'::uuid) AS chats_ref;
"""
        print(f"Safety check for {EXCLUDED_ADMIN_EMAIL} (must be all zeros):")
        print(run_cmd([
            "docker", "exec", "-i", args.pg_container,
            "psql", "-U", pg_user, "-d", pg_db,
        ], stdin_data=check_admin_sql))

    return 0


if __name__ == "__main__":
    raise SystemExit(main())
