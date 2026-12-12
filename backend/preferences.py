"""Session-scoped opt-in preferences for a single local operator."""

import time
from pydantic import BaseModel, ConfigDict, Field
from typing import Literal


class Preference(BaseModel):
    model_config = ConfigDict(extra="forbid", strict=True)
    name: Literal["preferred_app", "language", "search_topic"]
    value: str = Field(min_length=1, max_length=100)


class Search(BaseModel):
    model_config = ConfigDict(extra="forbid", strict=True)
    term: str = Field(default="", max_length=100)


def initialize(conn):
    conn.execute(
        "CREATE VIRTUAL TABLE IF NOT EXISTS preferences USING fts5(scope UNINDEXED, name, value, created UNINDEXED, expires UNINDEXED)"
    )
    conn.execute(
        "DELETE FROM preferences WHERE CAST(expires AS REAL) <= ?", (time.time(),)
    )


def save(conn, scope, item, ttl):
    initialize(conn)
    conn.execute("DELETE FROM preferences WHERE scope=? AND name=?", (scope, item.name))
    now = time.time()
    conn.execute(
        "INSERT INTO preferences VALUES (?,?,?,?,?)",
        (scope, item.name, item.value, now, now + ttl),
    )


def retrieve(conn, scope, term):
    initialize(conn)
    if term:
        quoted = '"' + term.replace('"', '""') + '"'
        rows = conn.execute(
            "SELECT name,value,created,expires FROM preferences WHERE scope=? AND preferences MATCH ? LIMIT 3",
            (scope, quoted),
        )
    else:
        rows = conn.execute(
            "SELECT name,value,created,expires FROM preferences WHERE scope=? LIMIT 3",
            (scope,),
        )
    return [
        dict(
            name=n,
            value=v,
            created=at,
            expires=expiry,
            scope="current_lease",
            source="operator_dashboard",
            trust="USER_APPROVED_MEMORY",
            sensitivity="private",
        )
        for n, v, at, expiry in rows
    ]


def delete(conn, scope=None):
    initialize(conn)
    if scope is None:
        conn.execute("DELETE FROM preferences")
    else:
        conn.execute("DELETE FROM preferences WHERE scope=?", (scope,))
