from __future__ import annotations

import base64
import hashlib
import hmac
import json
import mimetypes
import os
import re
import secrets
import shutil
import sqlite3
import subprocess
import tempfile
import time
import uuid
from datetime import datetime, timezone
from pathlib import Path
from typing import Any
from urllib.request import Request, urlopen
from urllib.error import HTTPError, URLError

from fastapi import FastAPI, File, Form, Header, HTTPException, UploadFile
from fastapi.responses import HTMLResponse, JSONResponse
from pydantic import BaseModel, Field

APP_VERSION = "2.0.0"
DB_PATH = Path(os.getenv("ROSHD_DATABASE", "./data/roshd.sqlite3"))
UPLOAD_DIR = Path(os.getenv("ROSHD_UPLOAD_DIR", "./data/receipts"))
JWT_SECRET = os.getenv("ROSHD_JWT_SECRET", "")
ADMIN_KEY = os.getenv("ROSHD_ADMIN_KEY", "")
TOKEN_DAYS = max(1, min(30, int(os.getenv("ROSHD_TOKEN_DAYS", "7"))))
AI_BASE_URL = os.getenv("AI_BASE_URL", "").rstrip("/")
AI_API_KEY = os.getenv("AI_API_KEY", "")
AI_MODEL = os.getenv("AI_MODEL", "")
AI_MAX_OUTPUT_TOKENS = max(256, min(8000, int(os.getenv("AI_MAX_OUTPUT_TOKENS", "1800"))))
OCR_MAX_FILE_MB = max(1, min(40, int(os.getenv("OCR_MAX_FILE_MB", "20"))))
OCR_MAX_PDF_PAGES = max(1, min(20, int(os.getenv("OCR_MAX_PDF_PAGES", "12"))))

DB_PATH.parent.mkdir(parents=True, exist_ok=True)
UPLOAD_DIR.mkdir(parents=True, exist_ok=True)

app = FastAPI(title="ROSHD API", version=APP_VERSION, docs_url=None, redoc_url=None)


def utc_now() -> str:
    return datetime.now(timezone.utc).isoformat(timespec="seconds")


def db() -> sqlite3.Connection:
    conn = sqlite3.connect(DB_PATH, timeout=20)
    conn.row_factory = sqlite3.Row
    conn.execute("PRAGMA foreign_keys=ON")
    return conn


def init_db() -> None:
    with db() as c:
        c.executescript("""
        CREATE TABLE IF NOT EXISTS users (
            id TEXT PRIMARY KEY,
            email TEXT NOT NULL UNIQUE,
            password_hash TEXT NOT NULL,
            device_id TEXT NOT NULL,
            active INTEGER NOT NULL DEFAULT 0,
            created_at TEXT NOT NULL,
            last_login TEXT
        );
        CREATE TABLE IF NOT EXISTS payments (
            id TEXT PRIMARY KEY,
            user_id TEXT NOT NULL REFERENCES users(id),
            amount INTEGER NOT NULL,
            transaction_reference TEXT NOT NULL,
            last4 TEXT,
            paid_at TEXT,
            receipt_path TEXT NOT NULL,
            status TEXT NOT NULL DEFAULT 'pending',
            admin_note TEXT,
            risk_flags TEXT NOT NULL DEFAULT '',
            receipt_sha256 TEXT,
            created_at TEXT NOT NULL,
            reviewed_at TEXT
        );
        CREATE TABLE IF NOT EXISTS feedback (
            id TEXT PRIMARY KEY,
            user_id TEXT NOT NULL REFERENCES users(id),
            category TEXT NOT NULL,
            message TEXT NOT NULL,
            status TEXT NOT NULL DEFAULT 'pending',
            created_at TEXT NOT NULL,
            reviewed_at TEXT
        );
        CREATE TABLE IF NOT EXISTS audit_log (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            actor TEXT NOT NULL,
            action TEXT NOT NULL,
            target_id TEXT,
            details TEXT,
            created_at TEXT NOT NULL
        );
        CREATE TABLE IF NOT EXISTS leaderboard_totals (
            user_id TEXT PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
            points INTEGER NOT NULL DEFAULT 0,
            updated_at TEXT NOT NULL
        );
        CREATE TABLE IF NOT EXISTS daily_leaderboard (
            user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
            day_key TEXT NOT NULL,
            points INTEGER NOT NULL DEFAULT 0,
            updated_at TEXT NOT NULL,
            PRIMARY KEY(user_id, day_key)
        );
        CREATE INDEX IF NOT EXISTS idx_leaderboard_total ON leaderboard_totals(points DESC, user_id ASC);
        CREATE INDEX IF NOT EXISTS idx_leaderboard_daily ON daily_leaderboard(day_key, points DESC, user_id ASC);
        CREATE INDEX IF NOT EXISTS idx_payments_status ON payments(status, created_at);
        CREATE INDEX IF NOT EXISTS idx_feedback_status ON feedback(status, created_at);
        """)
        payment_columns = {row[1] for row in c.execute("PRAGMA table_info(payments)").fetchall()}
        if "risk_flags" not in payment_columns:
            c.execute("ALTER TABLE payments ADD COLUMN risk_flags TEXT NOT NULL DEFAULT ''")
        if "receipt_sha256" not in payment_columns:
            c.execute("ALTER TABLE payments ADD COLUMN receipt_sha256 TEXT")


@app.on_event("startup")
def startup() -> None:
    init_db()


def b64url(data: bytes) -> str:
    return base64.urlsafe_b64encode(data).rstrip(b"=").decode("ascii")


def issue_token(user_id: str, device_id: str) -> str:
    if len(JWT_SECRET) < 32:
        raise HTTPException(503, "Server authentication is not configured securely.")
    header = b64url(json.dumps({"alg": "HS256", "typ": "JWT"}, separators=(",", ":")).encode())
    payload = b64url(json.dumps({
        "sub": user_id,
        "device": device_id,
        "iat": int(time.time()),
        "exp": int(time.time()) + TOKEN_DAYS * 86400,
    }, separators=(",", ":")).encode())
    unsigned = f"{header}.{payload}"
    signature = hmac.new(JWT_SECRET.encode(), unsigned.encode(), hashlib.sha256).digest()
    return f"{unsigned}.{b64url(signature)}"


def current_user(authorization: str | None) -> sqlite3.Row:
    if not authorization or not authorization.lower().startswith("bearer "):
        raise HTTPException(401, "Sign in required.")
    token = authorization.split(" ", 1)[1].strip()
    try:
        head, payload, signature = token.split(".")
        unsigned = f"{head}.{payload}"
        expected = b64url(hmac.new(JWT_SECRET.encode(), unsigned.encode(), hashlib.sha256).digest())
        if not hmac.compare_digest(signature, expected):
            raise ValueError("bad signature")
        claims = json.loads(base64.urlsafe_b64decode(payload + "=" * (-len(payload) % 4)))
        if int(claims.get("exp", 0)) < int(time.time()):
            raise ValueError("expired")
        with db() as c:
            row = c.execute("SELECT * FROM users WHERE id=?", (claims.get("sub"),)).fetchone()
        if row is None or row["device_id"] != claims.get("device"):
            raise ValueError("account/device mismatch")
        return row
    except Exception:
        raise HTTPException(401, "Session is invalid or expired. Sign in again.")


def require_admin(value: str | None) -> None:
    if len(ADMIN_KEY) < 24 or not value or not hmac.compare_digest(value, ADMIN_KEY):
        raise HTTPException(403, "Admin access denied.")


def password_hash(password: str, salt: bytes | None = None) -> str:
    salt = salt or secrets.token_bytes(16)
    digest = hashlib.pbkdf2_hmac("sha256", password.encode(), salt, 310_000)
    return f"pbkdf2_sha256${b64url(salt)}${b64url(digest)}"


def check_password(password: str, stored: str) -> bool:
    try:
        scheme, salt_text, digest_text = stored.split("$")
        if scheme != "pbkdf2_sha256":
            return False
        salt = base64.urlsafe_b64decode(salt_text + "=" * (-len(salt_text) % 4))
        expected = base64.urlsafe_b64decode(digest_text + "=" * (-len(digest_text) % 4))
        actual = hashlib.pbkdf2_hmac("sha256", password.encode(), salt, 310_000)
        return hmac.compare_digest(actual, expected)
    except Exception:
        return False


def audit(actor: str, action: str, target_id: str | None = None, details: str = "") -> None:
    with db() as c:
        c.execute(
            "INSERT INTO audit_log(actor,action,target_id,details,created_at) VALUES(?,?,?,?,?)",
            (actor, action, target_id, details[:2000], utc_now())
        )


class RegisterBody(BaseModel):
    email: str = Field(min_length=5, max_length=254)
    password: str = Field(min_length=10, max_length=128)
    device_id: str = Field(min_length=12, max_length=128)


class LoginBody(BaseModel):
    email: str = Field(min_length=5, max_length=254)
    password: str = Field(min_length=1, max_length=128)
    device_id: str = Field(min_length=12, max_length=128)


class AiBody(BaseModel):
    task: str = "chat"
    message: str = ""
    language: str = "fa"
    context: dict[str, Any] = Field(default_factory=dict)


class FeedbackBody(BaseModel):
    category: str = Field(min_length=2, max_length=40)
    message: str = Field(min_length=5, max_length=6000)


class LeaderboardSyncBody(BaseModel):
    total_points: int = Field(ge=0, le=5_000_000)
    day_key: str = Field(pattern=r"^\d{4}-\d{2}-\d{2}$")
    daily_points: int = Field(ge=0, le=100)


class DecisionBody(BaseModel):
    decision: str
    note: str = ""


@app.get("/health")
def health() -> dict[str, str]:
    return {
        "status": "ok",
        "version": APP_VERSION,
        "ai_configured": str(bool(AI_BASE_URL and AI_API_KEY and AI_MODEL)).lower()
    }


@app.post("/v1/auth/register")
def register(body: RegisterBody) -> dict[str, Any]:
    email = body.email.strip().lower()
    if not re.fullmatch(r"[^@\s]+@[^@\s]+\.[^@\s]+", email):
        raise HTTPException(400, "Email address is not valid.")
    if not re.fullmatch(r"[A-Za-z0-9._:-]{12,128}", body.device_id):
        raise HTTPException(400, "Device identifier is not valid.")
    user_id = str(uuid.uuid4())
    try:
        with db() as c:
            c.execute(
                "INSERT INTO users(id,email,password_hash,device_id,active,created_at) VALUES(?,?,?,?,0,?)",
                (user_id, email, password_hash(body.password), body.device_id, utc_now())
            )
    except sqlite3.IntegrityError:
        raise HTTPException(409, "An account with this email already exists.")
    audit(user_id, "register", user_id, "account created; activation pending")
    token = issue_token(user_id, body.device_id)
    return {
        "token": token,
        "user_id": user_id,
        "email": email,
        "active": False,
        "message": "Account created. Submit a payment request for manual activation."
    }


@app.post("/v1/auth/login")
def login(body: LoginBody) -> dict[str, Any]:
    email = body.email.strip().lower()
    with db() as c:
        row = c.execute("SELECT * FROM users WHERE email=?", (email,)).fetchone()
        if row is None or not check_password(body.password, row["password_hash"]):
            raise HTTPException(401, "Email or password is incorrect.")
        if row["device_id"] == "RESET_REQUIRED":
            c.execute(
                "UPDATE users SET device_id=?,last_login=? WHERE id=?",
                (body.device_id, utc_now(), row["id"])
            )
            row = c.execute("SELECT * FROM users WHERE id=?", (row["id"],)).fetchone()
        elif row["device_id"] != body.device_id:
            raise HTTPException(403, "This account is linked to another device. Contact the administrator to reset it.")
        c.execute("UPDATE users SET last_login=? WHERE id=?", (utc_now(), row["id"]))
    audit(row["id"], "login", row["id"])
    return {
        "token": issue_token(row["id"], body.device_id),
        "user_id": row["id"],
        "email": email,
        "active": bool(row["active"])
    }


@app.get("/v1/auth/me")
def me(authorization: str | None = Header(default=None)) -> dict[str, Any]:
    user = current_user(authorization)
    return {
        "user_id": user["id"],
        "email": user["email"],
        "active": bool(user["active"]),
        "created_at": user["created_at"]
    }


@app.post("/v1/payments")
async def create_payment(
    amount: int = Form(...),
    transaction_reference: str = Form(...),
    last4: str = Form(default=""),
    paid_at: str = Form(default=""),
    receipt_file: UploadFile = File(...),
    authorization: str | None = Header(default=None),
) -> dict[str, Any]:
    user = current_user(authorization)
    if amount <= 0 or amount > 100_000_000:
        raise HTTPException(400, "Amount is not valid.")
    if not transaction_reference.strip() or len(transaction_reference) > 120:
        raise HTTPException(400, "Transaction reference is required.")
    if last4 and not re.fullmatch(r"\d{4}", last4):
        raise HTTPException(400, "Last card digits must contain four numbers.")
    ext = Path(receipt_file.filename or "receipt").suffix.lower()
    if ext not in {".jpg", ".jpeg", ".png", ".webp", ".pdf"}:
        raise HTTPException(415, "Receipt must be JPG, PNG, WEBP, or PDF.")
    payload = await receipt_file.read((OCR_MAX_FILE_MB * 1024 * 1024) + 1)
    if not payload or len(payload) > OCR_MAX_FILE_MB * 1024 * 1024:
        raise HTTPException(413, "Receipt file is empty or too large.")
    payment_id = str(uuid.uuid4())
    safe_path = UPLOAD_DIR / f"{payment_id}{ext}"
    receipt_hash = hashlib.sha256(payload).hexdigest()
    now = utc_now()
    flags: list[str] = []
    with db() as c:
        if c.execute(
            "SELECT 1 FROM payments WHERE transaction_reference=? LIMIT 1",
            (transaction_reference.strip(),)
        ).fetchone():
            flags.append("duplicate_transaction_reference")
        if c.execute(
            "SELECT 1 FROM payments WHERE receipt_sha256=? LIMIT 1",
            (receipt_hash,)
        ).fetchone():
            flags.append("duplicate_receipt_file")
        recent = c.execute(
            "SELECT COUNT(*) FROM payments WHERE user_id=? AND datetime(created_at)>=datetime('now','-10 minutes')",
            (user["id"],)
        ).fetchone()[0]
        if recent >= 3:
            flags.append("repeated_recent_requests")
        safe_path.write_bytes(payload)
        c.execute(
            """INSERT INTO payments(
                id,user_id,amount,transaction_reference,last4,paid_at,
                receipt_path,status,admin_note,risk_flags,receipt_sha256,created_at
            ) VALUES(?,?,?,?,?,?,?,'pending','',?,?,?)""",
            (
                payment_id, user["id"], amount, transaction_reference.strip(),
                last4, paid_at[:80], str(safe_path), ",".join(flags), receipt_hash, now
            )
        )
    audit(
        user["id"], "payment_submitted", payment_id,
        f"amount={amount}; reference={transaction_reference[:100]}; flags={','.join(flags)}"
    )
    return {
        "payment_id": payment_id,
        "status": "pending",
        "risk_flags": flags,
        "message": "Payment request submitted for manual review."
    }


@app.post("/v1/leaderboard/sync")
def sync_leaderboard(
    body: LeaderboardSyncBody,
    authorization: str | None = Header(default=None)
) -> dict[str, Any]:
    user = current_user(authorization)
    if not bool(user["active"]):
        raise HTTPException(402, "Account is not active.")
    try:
        datetime.strptime(body.day_key, "%Y-%m-%d")
    except ValueError:
        raise HTTPException(400, "day_key must be a real Gregorian date in YYYY-MM-DD format.")
    now = utc_now()
    with db() as c:
        c.execute(
            """INSERT INTO leaderboard_totals(user_id,points,updated_at) VALUES(?,?,?)
               ON CONFLICT(user_id) DO UPDATE
               SET points=MAX(points,excluded.points),updated_at=excluded.updated_at""",
            (user["id"], body.total_points, now)
        )
        c.execute(
            """INSERT INTO daily_leaderboard(user_id,day_key,points,updated_at) VALUES(?,?,?,?)
               ON CONFLICT(user_id,day_key) DO UPDATE
               SET points=MAX(points,excluded.points),updated_at=excluded.updated_at""",
            (user["id"], body.day_key, body.daily_points, now)
        )
    audit(
        user["id"], "leaderboard_sync", user["id"],
        f"total={body.total_points}; daily={body.daily_points}; day={body.day_key}"
    )
    return {"status": "synced", "day_key": body.day_key}


@app.get("/v1/leaderboard")
def get_leaderboard(
    scope: str = "total",
    day_key: str = "",
    authorization: str | None = Header(default=None)
) -> dict[str, Any]:
    user = current_user(authorization)
    if not bool(user["active"]):
        raise HTTPException(402, "Account is not active.")
    if scope not in {"total", "daily"}:
        raise HTTPException(400, "scope must be total or daily.")
    if scope == "daily":
        try:
            datetime.strptime(day_key, "%Y-%m-%d")
        except ValueError:
            raise HTTPException(400, "A valid day_key is required for daily ranking.")
        table = "daily_leaderboard"
        where = "s.day_key=? AND u.active=1"
        params: tuple[Any, ...] = (day_key,)
        user_row_query = "SELECT points FROM daily_leaderboard WHERE user_id=? AND day_key=?"
        user_row_params: tuple[Any, ...] = (user["id"], day_key)
    else:
        table = "leaderboard_totals"
        where = "u.active=1"
        params = ()
        user_row_query = "SELECT points FROM leaderboard_totals WHERE user_id=?"
        user_row_params = (user["id"],)
    with db() as c:
        user_score_row = c.execute(user_row_query, user_row_params).fetchone()
        user_score = int(user_score_row["points"]) if user_score_row else None
        rank = None
        if user_score is not None:
            if scope == "daily":
                rank_row = c.execute(
                    f"""SELECT COUNT(*)+1 AS rank FROM {table} s JOIN users u ON u.id=s.user_id
                        WHERE {where} AND (s.points>? OR (s.points=? AND s.user_id<?))""",
                    (*params, user_score, user_score, user["id"])
                ).fetchone()
            else:
                rank_row = c.execute(
                    f"""SELECT COUNT(*)+1 AS rank FROM {table} s JOIN users u ON u.id=s.user_id
                        WHERE {where} AND (s.points>? OR (s.points=? AND s.user_id<?))""",
                    (user_score, user_score, user["id"])
                ).fetchone()
            rank = int(rank_row["rank"])
        rows = c.execute(
            f"""SELECT s.user_id,s.points FROM {table} s JOIN users u ON u.id=s.user_id
                WHERE {where} ORDER BY s.points DESC,s.user_id ASC LIMIT 5""",
            params
        ).fetchall()
    top = [
        {"label": f"Student-{row['user_id'][:4]}", "points": int(row["points"]), "rank": i + 1}
        for i, row in enumerate(rows)
    ]
    return {
        "scope": scope,
        "day_key": day_key if scope == "daily" else None,
        "rank": rank,
        "score": user_score,
        "top5": top,
        "score_source": "user_reported"
    }


@app.post("/v1/feedback")
def submit_feedback(
    body: FeedbackBody,
    authorization: str | None = Header(default=None)
) -> dict[str, Any]:
    user = current_user(authorization)
    allowed = {"suggestion", "important_criticism", "bug"}
    if body.category not in allowed:
        raise HTTPException(400, "Feedback category is not supported.")
    item_id = str(uuid.uuid4())
    with db() as c:
        c.execute(
            "INSERT INTO feedback(id,user_id,category,message,status,created_at) VALUES(?,?,?,?, 'pending', ?)",
            (item_id, user["id"], body.category, body.message.strip(), utc_now())
        )
    audit(user["id"], "feedback_submitted", item_id, body.category)
    return {"feedback_id": item_id, "status": "pending"}


def ai_call(system_prompt: str, user_prompt: str, language: str) -> str:
    if not (AI_BASE_URL and AI_API_KEY and AI_MODEL):
        raise HTTPException(503, "Online AI provider is not configured on the server.")
    lang_names = {"fa": "Persian", "ar": "Arabic", "en": "English"}
    language_name = lang_names.get(language, "Persian")
    payload = {
        "model": AI_MODEL,
        "messages": [
            {
                "role": "system",
                "content": f"{system_prompt}\nRespond only in {language_name}. Do not claim to know data that is not provided."
            },
            {"role": "user", "content": user_prompt}
        ],
        "temperature": 0.35,
        "max_tokens": AI_MAX_OUTPUT_TOKENS
    }
    req = Request(
        f"{AI_BASE_URL}/chat/completions",
        data=json.dumps(payload).encode(),
        headers={
            "Content-Type": "application/json",
            "Authorization": f"Bearer {AI_API_KEY}"
        },
        method="POST"
    )
    try:
        with urlopen(req, timeout=75) as response:
            data = json.loads(response.read().decode("utf-8"))
        return str(data["choices"][0]["message"]["content"]).strip()
    except HTTPError as exc:
        detail = exc.read(1000).decode("utf-8", errors="replace")
        raise HTTPException(502, f"AI provider returned HTTP {exc.code}: {detail[:500]}")
    except (URLError, TimeoutError, KeyError, ValueError) as exc:
        raise HTTPException(502, f"AI provider request failed: {str(exc)[:300]}")


@app.post("/v1/ai")
def ai(body: AiBody, authorization: str | None = Header(default=None)) -> dict[str, Any]:
    user = current_user(authorization)
    if not bool(user["active"]):
        raise HTTPException(402, "Account is not active yet. Submit a payment request and wait for admin approval.")
    language = body.language if body.language in {"fa", "ar", "en"} else "fa"
    task = body.task.strip().lower()
    context = json.dumps(body.context, ensure_ascii=False)[:18000]
    message = body.message[:100000]

    if task == "chat":
        system = "You are ROSHD, a supportive study companion. Use the supplied student records carefully. Do not invent grades or claim to have changed app records. Keep health advice general and non-diagnostic."
        prompt = f"Student message:\n{message}\n\nApp context (private user-provided data):\n{context}"
        return {"reply": ai_call(system, prompt, language)}
    if task == "key_points":
        system = "Extract accurate key points from the supplied study note. Do not add information absent from the source. Use concise headings and numbered points."
        return {
            "reply": ai_call(
                system,
                f"Task: {message}\n\nStudy note:\n{body.context.get('notes_text', '')[:100000]}",
                language
            )
        }
    if task == "generate_quiz":
        try:
            requested_count = max(1, min(50, int(body.context.get("question_count", 10) or 10)))
        except (TypeError, ValueError):
            requested_count = 10
        requested_type = str(body.context.get("question_type", "mixed")).lower()
        requested_difficulty = str(body.context.get("difficulty", "normal")).lower()
        type_instruction = {
            "multiple_choice": "Create multiple-choice questions only.",
            "written": "Create written-response questions only.",
            "mixed": "Create a balanced mix of multiple-choice and written-response questions."
        }.get(requested_type, "Create a balanced mix of multiple-choice and written-response questions.")
        difficulty_instruction = {
            "easy": "Use easy, direct recall questions.",
            "normal": "Use moderate questions requiring understanding.",
            "hard": "Use challenging questions requiring comparison or application.",
            "very_hard": "Use very challenging questions requiring deeper reasoning, but remain strictly within the supplied note."
        }.get(requested_difficulty, "Use moderate questions requiring understanding.")
        system = (
            "Create questions ONLY from the supplied study note. Return valid JSON only, no markdown. "
            "Schema: {\"questions\":[{\"prompt\":\"...\",\"type\":\"mcq\",\"options\":[\"...\",\"...\",\"...\",\"...\"],\"correctIndex\":0},{\"prompt\":\"...\",\"type\":\"written\"}]}. "
            "For MCQ include exactly four plausible options and a correctIndex 0..3. Do not include an answer key outside correctIndex."
        )
        quiz_request = (
            f"Language={language}. Requested question count: exactly {requested_count}. "
            f"{type_instruction} {difficulty_instruction} User request: {message}\n"
            f"Study note:\n{body.context.get('notes_text', '')[:100000]}"
        )
        raw = ai_call(system, quiz_request, language)
        try:
            start, end = raw.find("{"), raw.rfind("}")
            parsed = json.loads(raw[start:end + 1])
            if isinstance(parsed.get("questions"), list):
                parsed["questions"] = parsed["questions"][:requested_count]
                return parsed
            return {"reply": raw}
        except Exception:
            return {"reply": raw}
    if task == "grade_written":
        system = "Evaluate the student's written answer only against the supplied study note and rubric. Give a cautious score and concise feedback; do not pretend certainty."
        return {"reply": ai_call(system, f"Question: {message}\nContext:\n{context}", language)}
    if task in {"health_review", "health_analysis"}:
        system = "Give general, non-diagnostic wellness information only. Do not diagnose, prescribe, or infer a condition. Recommend a qualified clinician for concerns and urgent local emergency help for severe symptoms."
        return {"reply": ai_call(system, f"Review the user's self-entered health records. Explain limitations.\n{context}", language)}
    raise HTTPException(400, "Unknown AI task.")


@app.post("/v1/ocr")
async def ocr_note(
    file: UploadFile = File(...),
    language: str = Form(default="fa"),
    authorization: str | None = Header(default=None)
) -> dict[str, str]:
    user = current_user(authorization)
    if not bool(user["active"]):
        raise HTTPException(402, "Account is not active.")
    content = await file.read((OCR_MAX_FILE_MB * 1024 * 1024) + 1)
    if not content or len(content) > OCR_MAX_FILE_MB * 1024 * 1024:
        raise HTTPException(413, "File is empty or exceeds the OCR size limit.")
    name = Path(file.filename or "note.pdf").name
    with tempfile.TemporaryDirectory(prefix="roshd-ocr-") as temp_dir:
        src = Path(temp_dir) / name
        src.write_bytes(content)
        text = ""
        if src.suffix.lower() == ".pdf":
            pdftotext = shutil.which("pdftotext")
            if pdftotext:
                try:
                    result = subprocess.run(
                        [pdftotext, "-layout", str(src), "-"],
                        capture_output=True,
                        timeout=25,
                        check=False
                    )
                    text = result.stdout.decode("utf-8", errors="replace").strip()
                except Exception:
                    text = ""
        else:
            if src.suffix.lower() not in {".png", ".jpg", ".jpeg", ".webp", ".tif", ".tiff"}:
                raise HTTPException(415, "Only PDF or image files are supported for OCR.")
        if len(text) < 40:
            tesseract = shutil.which("tesseract")
            if not tesseract:
                raise HTTPException(503, "OCR service is not installed on this server.")
            lang = {"fa": "fas+eng", "ar": "ara+eng", "en": "eng"}.get(language, "fas+eng")
            if src.suffix.lower() == ".pdf":
                poppler = shutil.which("pdftoppm")
                if not poppler:
                    raise HTTPException(503, "PDF page renderer is not installed.")
                prefix = str(Path(temp_dir) / "page")
                try:
                    subprocess.run(
                        [poppler, "-png", "-f", "1", "-l", str(OCR_MAX_PDF_PAGES), str(src), prefix],
                        capture_output=True,
                        timeout=90,
                        check=True
                    )
                except subprocess.CalledProcessError:
                    raise HTTPException(422, "Could not render the PDF for OCR.")
                page_files = sorted(Path(temp_dir).glob("page-*.png"))
            else:
                page_files = [src]
            results: list[str] = []
            for page_file in page_files[:OCR_MAX_PDF_PAGES]:
                try:
                    result = subprocess.run(
                        [tesseract, str(page_file), "stdout", "-l", lang],
                        capture_output=True,
                        timeout=45,
                        check=False
                    )
                    if result.returncode == 0:
                        results.append(result.stdout.decode("utf-8", errors="replace"))
                except Exception:
                    continue
            text = "\n".join(results).strip()
        if len(text) < 20:
            raise HTTPException(422, "No readable text was found in the document.")
        audit(user["id"], "ocr", None, f"file={name[:100]}; chars={len(text)}")
        return {"text": text[:250000], "source": "ocr_or_pdf_text"}


@app.get("/v1/admin/payments")
def admin_payments(x_admin_key: str | None = Header(default=None)) -> list[dict[str, Any]]:
    require_admin(x_admin_key)
    with db() as c:
        rows = c.execute(
            "SELECT p.*,u.email,u.id AS account_id FROM payments p JOIN users u ON u.id=p.user_id ORDER BY p.created_at DESC LIMIT 300"
        ).fetchall()
    return [
        {k: row[k] for k in row.keys() if k not in {"receipt_path", "receipt_sha256"}}
        | {"has_receipt": bool(row["receipt_path"])}
        for row in rows
    ]


@app.get("/v1/admin/receipt/{payment_id}")
def admin_receipt(payment_id: str, x_admin_key: str | None = Header(default=None)) -> JSONResponse:
    require_admin(x_admin_key)
    with db() as c:
        row = c.execute("SELECT receipt_path FROM payments WHERE id=?", (payment_id,)).fetchone()
    if row is None:
        raise HTTPException(404, "Payment not found.")
    path = Path(row["receipt_path"])
    if not path.exists():
        raise HTTPException(404, "Receipt file not found.")
    mime = mimetypes.guess_type(path.name)[0] or "application/octet-stream"
    return JSONResponse({
        "filename": path.name,
        "mime": mime,
        "base64": base64.b64encode(path.read_bytes()).decode()
    })


@app.post("/v1/admin/payments/{payment_id}/decision")
def admin_payment_decision(
    payment_id: str,
    body: DecisionBody,
    x_admin_key: str | None = Header(default=None)
) -> dict[str, str]:
    require_admin(x_admin_key)
    decision = body.decision.lower()
    if decision not in {"approve", "reject"}:
        raise HTTPException(400, "Decision must be approve or reject.")
    status = "approved" if decision == "approve" else "rejected"
    with db() as c:
        row = c.execute("SELECT user_id FROM payments WHERE id=?", (payment_id,)).fetchone()
        if row is None:
            raise HTTPException(404, "Payment not found.")
        c.execute(
            "UPDATE payments SET status=?,admin_note=?,reviewed_at=? WHERE id=?",
            (status, body.note[:1000], utc_now(), payment_id)
        )
        if decision == "approve":
            c.execute("UPDATE users SET active=1 WHERE id=?", (row["user_id"],))
    audit("admin", f"payment_{status}", payment_id, body.note)
    return {"status": status}


@app.get("/v1/admin/feedback")
def admin_feedback(x_admin_key: str | None = Header(default=None)) -> list[dict[str, Any]]:
    require_admin(x_admin_key)
    with db() as c:
        rows = c.execute(
            "SELECT f.*,u.email FROM feedback f JOIN users u ON u.id=f.user_id ORDER BY f.created_at DESC LIMIT 300"
        ).fetchall()
    return [dict(row) for row in rows]


@app.post("/v1/admin/feedback/{feedback_id}/decision")
def admin_feedback_decision(
    feedback_id: str,
    body: DecisionBody,
    x_admin_key: str | None = Header(default=None)
) -> dict[str, str]:
    require_admin(x_admin_key)
    status = body.decision.lower()
    if status not in {"reviewed", "dismissed", "important"}:
        raise HTTPException(400, "Unsupported feedback status.")
    with db() as c:
        cur = c.execute(
            "UPDATE feedback SET status=?,reviewed_at=? WHERE id=?",
            (status, utc_now(), feedback_id)
        )
        if cur.rowcount == 0:
            raise HTTPException(404, "Feedback not found.")
    audit("admin", f"feedback_{status}", feedback_id, body.note)
    return {"status": status}


@app.get("/v1/admin/users")
def admin_users(x_admin_key: str | None = Header(default=None)) -> list[dict[str, Any]]:
    require_admin(x_admin_key)
    with db() as c:
        rows = c.execute(
            "SELECT id,email,device_id,active,created_at,last_login FROM users ORDER BY created_at DESC LIMIT 500"
        ).fetchall()
    return [dict(row) for row in rows]


@app.post("/v1/admin/users/{user_id}/activation")
def admin_user_activation(
    user_id: str,
    body: DecisionBody,
    x_admin_key: str | None = Header(default=None)
) -> dict[str, str]:
    require_admin(x_admin_key)
    active = body.decision.lower() == "activate"
    if body.decision.lower() not in {"activate", "deactivate"}:
        raise HTTPException(400, "Decision must be activate or deactivate.")
    with db() as c:
        cur = c.execute(
            "UPDATE users SET active=? WHERE id=?",
            (1 if active else 0, user_id)
        )
        if cur.rowcount == 0:
            raise HTTPException(404, "User not found.")
    audit("admin", "user_activation_changed", user_id, body.decision)
    return {"status": "active" if active else "inactive"}


@app.post("/v1/admin/users/{user_id}/reset-device")
def admin_reset_device(user_id: str, x_admin_key: str | None = Header(default=None)) -> dict[str, str]:
    require_admin(x_admin_key)
    with db() as c:
        cur = c.execute("UPDATE users SET device_id='RESET_REQUIRED' WHERE id=?", (user_id,))
        if cur.rowcount == 0:
            raise HTTPException(404, "User not found.")
    audit("admin", "device_reset", user_id)
    return {"status": "reset_required"}


@app.get("/v1/admin/audit")
def admin_audit(x_admin_key: str | None = Header(default=None)) -> list[dict[str, Any]]:
    require_admin(x_admin_key)
    with db() as c:
        rows = c.execute(
            "SELECT actor,action,target_id,details,created_at FROM audit_log ORDER BY id DESC LIMIT 500"
        ).fetchall()
    return [dict(row) for row in rows]


@app.get("/v1/payments/mine")
def my_payments(authorization: str | None = Header(default=None)) -> list[dict[str, Any]]:
    user = current_user(authorization)
    with db() as c:
        rows = c.execute(
            "SELECT id,amount,transaction_reference,status,created_at,reviewed_at,admin_note "
            "FROM payments WHERE user_id=? ORDER BY created_at DESC LIMIT 50",
            (user["id"],)
        ).fetchall()
    return [dict(row) for row in rows]


@app.get("/admin", response_class=HTMLResponse)
def admin_panel() -> str:
    return r"""<!doctype html>
<html lang="fa" dir="rtl">
<meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>پنل مدیریت ROSHD</title>
<style>
body{font-family:Tahoma,Arial;background:#f2f5fa;color:#19283b;margin:0;padding:24px}
main{max-width:1100px;margin:auto}
.card{background:white;border:1px solid #dfe6ef;border-radius:18px;padding:18px;margin:14px 0}
input,button,textarea{font:inherit;padding:10px;border-radius:10px;border:1px solid #ccd6e3}
button{background:#2469b5;color:white;border:0;cursor:pointer;margin:3px}
pre{white-space:pre-wrap;overflow-wrap:anywhere}
.row{border-top:1px solid #e5eaf0;padding:12px 0}
.muted{color:#66778d;font-size:13px}
</style>
<main>
<h1>پنل مدیریت ROSHD</h1>
<p class="muted">رسیدها را در اپ بانکی بررسی کن؛ تأیید این پنل به‌تنهایی جای بررسی بانکی را نمی‌گیرد.</p>
<section class="card">
<label>کلید مدیر <input id="key" type="password" style="width:min(420px,95%)"></label>
<button onclick="loadAll()">ورود و بارگذاری</button>
<span id="status"></span>
</section>
<section class="card"><h2>درخواست‌های پرداخت</h2><div id="payments">برای بارگذاری، کلید مدیر را وارد کن.</div></section>
<section class="card"><h2>پیشنهادها و انتقادها</h2><div id="feedback"></div></section>
<section class="card"><h2>کاربران</h2><div id="users"></div></section>
</main>
<script>
const $=id=>document.getElementById(id);
const headers=()=>({'X-Admin-Key':$('key').value,'Content-Type':'application/json'});
async function api(path,opts={}){
  const r=await fetch(path,{...opts,headers:{...headers(),...(opts.headers||{})}});
  if(!r.ok)throw Error(await r.text());
  return r.json();
}
async function loadAll(){
  try{
    $('status').textContent='در حال دریافت...';
    const [p,f,u]=await Promise.all([
      api('/v1/admin/payments'),
      api('/v1/admin/feedback'),
      api('/v1/admin/users')
    ]);
    $('payments').innerHTML=p.map(x=>`
      <div class="row">
        <b>${esc(x.email)}</b> • ${esc(x.amount)} • ${esc(x.status)}<br>
        شناسه: ${esc(x.id)}<br>
        کد پیگیری: ${esc(x.transaction_reference)} • چهار رقم کارت: ${esc(x.last4||'—')} • تاریخ: ${esc(x.paid_at||'—')}<br>
        پرچم‌های بررسی: ${esc(x.risk_flags||'بدون پرچم خودکار')}<br>
        <button onclick="receipt('${x.id}')">مشاهده رسید</button>
        <button onclick="decidePay('${x.id}','approve')">تأیید پرداخت</button>
        <button onclick="decidePay('${x.id}','reject')">رد درخواست</button>
      </div>`).join('')||'موردی نیست';
    $('feedback').innerHTML=f.map(x=>`
      <div class="row">
        <b>${esc(x.email)}</b> • ${esc(x.category)} • ${esc(x.status)}
        <pre>${esc(x.message)}</pre>
        <button onclick="decideFb('${x.id}','reviewed')">بررسی شد</button>
        <button onclick="decideFb('${x.id}','important')">مهم</button>
        <button onclick="decideFb('${x.id}','dismissed')">رد</button>
      </div>`).join('')||'موردی نیست';
    $('users').innerHTML=u.map(x=>`
      <div class="row">
        <b>${esc(x.email)}</b> • ${x.active?'فعال':'غیرفعال'}<br>
        ${esc(x.id)}<br>
        <button onclick="activation('${x.id}','activate')">فعال‌سازی</button>
        <button onclick="activation('${x.id}','deactivate')">غیرفعال‌سازی</button>
        <button onclick="resetDevice('${x.id}')">بازنشانی دستگاه</button>
      </div>`).join('')||'موردی نیست';
    $('status').textContent='بارگذاری شد';
  }catch(e){$('status').textContent='خطا: '+e.message}
}
function esc(s){
  return String(s).replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
}
async function decidePay(id,d){
  const note=prompt('یادداشت مدیر (اختیاری)')||'';
  await api('/v1/admin/payments/'+id+'/decision',{method:'POST',body:JSON.stringify({decision:d,note})});
  loadAll();
}
async function decideFb(id,d){
  await api('/v1/admin/feedback/'+id+'/decision',{method:'POST',body:JSON.stringify({decision:d})});
  loadAll();
}
async function activation(id,d){
  await api('/v1/admin/users/'+id+'/activation',{method:'POST',body:JSON.stringify({decision:d})});
  loadAll();
}
async function resetDevice(id){
  if(!confirm('ورود بعدی این حساب می‌تواند به دستگاه جدید متصل شود. ادامه؟'))return;
  await api('/v1/admin/users/'+id+'/reset-device',{method:'POST'});
  loadAll();
}
async function receipt(id){
  const x=await api('/v1/admin/receipt/'+id);
  const w=window.open();
  if(!w)return;
  const mime=x.mime||'application/octet-stream';
  w.document.write(`<iframe style="width:100%;height:100vh;border:0" src="data:${mime};base64,${x.base64}"></iframe>`);
}
</script>
</html>"""
