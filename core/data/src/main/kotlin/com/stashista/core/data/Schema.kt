package com.stashista.core.data

/**
 * The schema of PLAN section 5, version 1, and the steps after it. Only what Android 8 (SQLite 3.18) can run:
 * no `ON CONFLICT ... DO UPDATE`, no window functions, no `RETURNING`.
 */
internal object Schema {
    val V1: List<String> = listOf(
        """CREATE TABLE links(
  id INTEGER PRIMARY KEY AUTOINCREMENT, url TEXT NOT NULL UNIQUE, canonical_key TEXT NOT NULL UNIQUE CHECK(canonical_key <> ''),
  title TEXT NOT NULL DEFAULT '', description TEXT NOT NULL DEFAULT '', image_url TEXT, favicon_url TEXT,
  domain TEXT NOT NULL DEFAULT '', category TEXT NOT NULL, folder_path TEXT NOT NULL COLLATE NOCASE, social_app TEXT,
  creator_id TEXT, is_image INTEGER NOT NULL DEFAULT 0, price TEXT, original_price TEXT,
  price_approx INTEGER NOT NULL DEFAULT 0, sold_out INTEGER NOT NULL DEFAULT 0, in_cart INTEGER NOT NULL DEFAULT 0,
  is_order INTEGER NOT NULL DEFAULT 0, ordered_at INTEGER, category_locked INTEGER NOT NULL DEFAULT 0,
  title_locked INTEGER NOT NULL DEFAULT 0, user_sorted INTEGER NOT NULL DEFAULT 0, ai_sorted_at INTEGER,
  created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL)""",
        "CREATE INDEX idx_links_folder ON links(folder_path)",
        "CREATE INDEX idx_links_creator ON links(creator_id)",
        "CREATE INDEX idx_links_created ON links(created_at)",
        """CREATE TABLE link_tags(
  link_id INTEGER NOT NULL REFERENCES links(id) ON DELETE CASCADE, folder_path TEXT NOT NULL COLLATE NOCASE,
  source TEXT NOT NULL, created_at INTEGER NOT NULL, PRIMARY KEY(link_id, folder_path))""",
        "CREATE INDEX idx_tags_folder ON link_tags(folder_path)",
        """CREATE TABLE folders(
  id INTEGER PRIMARY KEY AUTOINCREMENT, path TEXT NOT NULL COLLATE NOCASE UNIQUE, parent_path TEXT COLLATE NOCASE,
  origin TEXT NOT NULL, created_at INTEGER NOT NULL)""",
        "CREATE INDEX idx_folders_parent ON folders(parent_path)",
        """CREATE TABLE pending(
  id INTEGER PRIMARY KEY AUTOINCREMENT, url TEXT NOT NULL UNIQUE, title TEXT, folder_path TEXT, added_at INTEGER NOT NULL,
  attempts INTEGER NOT NULL DEFAULT 0, last_error TEXT)""",

        """CREATE TABLE creators(
  id TEXT PRIMARY KEY, platform TEXT NOT NULL COLLATE NOCASE, handle TEXT NOT NULL, display_name TEXT, profile_url TEXT NOT NULL,
  avatar_url TEXT, followers INTEGER, bio_links TEXT NOT NULL DEFAULT '[]', person_id INTEGER, updated_at INTEGER NOT NULL DEFAULT 0)""",
        "CREATE INDEX idx_creators_platform ON creators(platform)",
        "CREATE INDEX idx_creators_person ON creators(person_id)",
        """CREATE TABLE creator_matches(
  a_id TEXT NOT NULL, b_id TEXT NOT NULL, strength TEXT NOT NULL, answer TEXT,
  updated_at INTEGER NOT NULL, PRIMARY KEY(a_id, b_id), CHECK(a_id < b_id))""",
        """CREATE TABLE creator_sites(
  id INTEGER PRIMARY KEY AUTOINCREMENT, creator_id TEXT NOT NULL REFERENCES creators(id) ON DELETE CASCADE, url TEXT NOT NULL,
  domain TEXT NOT NULL, kind TEXT NOT NULL, added_by_user INTEGER NOT NULL DEFAULT 0, checked_at INTEGER NOT NULL,
  UNIQUE(creator_id, domain))""",
        """CREATE TABLE site_prices(
  domain TEXT PRIMARY KEY, min_price REAL NOT NULL, max_price REAL NOT NULL, currency TEXT, source TEXT NOT NULL,
  approximate INTEGER NOT NULL DEFAULT 0, updated_at INTEGER NOT NULL)""",
        "CREATE TABLE site_checks(domain TEXT PRIMARY KEY, failures INTEGER NOT NULL DEFAULT 0, last_failed_at INTEGER, ai_checked_at INTEGER)",

        """CREATE TABLE my_profiles(
  id INTEGER PRIMARY KEY AUTOINCREMENT, share_id TEXT NOT NULL UNIQUE, name TEXT NOT NULL, about TEXT NOT NULL DEFAULT '',
  photo_file TEXT, created_at INTEGER NOT NULL)""",
        """CREATE TABLE my_profile_links(
  profile_id INTEGER NOT NULL REFERENCES my_profiles(id) ON DELETE CASCADE,
  link_id INTEGER NOT NULL REFERENCES links(id) ON DELETE CASCADE, added_at INTEGER NOT NULL, PRIMARY KEY(profile_id, link_id))""",
        "CREATE INDEX idx_profile_links_link ON my_profile_links(link_id)",
        """CREATE TABLE saved_profiles(
  id INTEGER PRIMARY KEY AUTOINCREMENT, kind TEXT NOT NULL, share_id TEXT NOT NULL, owner_name TEXT NOT NULL, name TEXT,
  about TEXT, title TEXT NOT NULL UNIQUE, shared_on TEXT NOT NULL, received_at INTEGER NOT NULL, photo_file TEXT)""",
        """CREATE TABLE saved_folders(
  profile_id INTEGER NOT NULL REFERENCES saved_profiles(id) ON DELETE CASCADE, path TEXT NOT NULL, PRIMARY KEY(profile_id, path))""",
        """CREATE TABLE saved_links(
  id INTEGER PRIMARY KEY AUTOINCREMENT, profile_id INTEGER NOT NULL REFERENCES saved_profiles(id) ON DELETE CASCADE,
  url TEXT NOT NULL, title TEXT NOT NULL, description TEXT NOT NULL DEFAULT '', category TEXT NOT NULL, folders TEXT NOT NULL,
  site_name TEXT, price_now TEXT, price_was TEXT, price_currency TEXT, sold_out INTEGER NOT NULL DEFAULT 0,
  price_approx INTEGER NOT NULL DEFAULT 0, creator_site TEXT, creator_handle TEXT, image_url TEXT)""",
        "CREATE INDEX idx_saved_links_profile ON saved_links(profile_id)",

        """CREATE TABLE api_keys(
  id INTEGER PRIMARY KEY AUTOINCREMENT, provider TEXT NOT NULL, nickname TEXT NOT NULL, last4 TEXT NOT NULL,
  secret_id TEXT NOT NULL UNIQUE, secret BLOB NOT NULL,
  enabled INTEGER NOT NULL DEFAULT 1, sort_order INTEGER NOT NULL, state TEXT NOT NULL DEFAULT 'OK', created_at INTEGER NOT NULL)""",
        """CREATE TABLE api_key_rests(
  key_id INTEGER NOT NULL REFERENCES api_keys(id) ON DELETE CASCADE, model TEXT NOT NULL, until INTEGER NOT NULL, PRIMARY KEY(key_id, model))""",
        "CREATE TABLE ai_models(provider TEXT PRIMARY KEY, models TEXT NOT NULL, checked_at INTEGER NOT NULL)",
        """CREATE TABLE ai_cache(
  canonical_key TEXT NOT NULL, job TEXT NOT NULL, prompt_version INTEGER NOT NULL, model TEXT NOT NULL, answer TEXT NOT NULL,
  created_at INTEGER NOT NULL, PRIMARY KEY(canonical_key, job, prompt_version, model))""",
        "CREATE TABLE ai_usage(day TEXT NOT NULL, provider TEXT NOT NULL, requests INTEGER NOT NULL DEFAULT 0, tokens INTEGER NOT NULL DEFAULT 0, PRIMARY KEY(day, provider))",
        """CREATE TABLE ai_queue(
  link_id INTEGER NOT NULL REFERENCES links(id) ON DELETE CASCADE, job TEXT NOT NULL, input TEXT NOT NULL, attempts INTEGER NOT NULL DEFAULT 0,
  not_before INTEGER NOT NULL DEFAULT 0, added_at INTEGER NOT NULL, PRIMARY KEY(link_id, job))""",

        "CREATE TABLE personal_details(id INTEGER PRIMARY KEY AUTOINCREMENT, secret_id TEXT NOT NULL UNIQUE, secret BLOB NOT NULL, sort_order INTEGER NOT NULL)",
        "CREATE TABLE history(id INTEGER PRIMARY KEY AUTOINCREMENT, url TEXT NOT NULL, title TEXT NOT NULL DEFAULT '', visited_at INTEGER NOT NULL)",
        "CREATE INDEX idx_history_visited ON history(visited_at)",
        "CREATE TABLE settings(name TEXT PRIMARY KEY, value TEXT NOT NULL)",
        "CREATE TABLE import_journal(id INTEGER PRIMARY KEY, step TEXT NOT NULL, files TEXT NOT NULL)",
    )

    /** Version 1 to 2 (REDESIGN 5.1). Adds only. A fresh install runs it too, so both ways give the same schema. */
    val V2: List<String> = listOf(
        "ALTER TABLE links ADD COLUMN kind TEXT NOT NULL DEFAULT 'LINK'",
        "ALTER TABLE links ADD COLUMN detail TEXT NOT NULL DEFAULT ''",
        "ALTER TABLE links ADD COLUMN favourite INTEGER NOT NULL DEFAULT 0",
        "ALTER TABLE links ADD COLUMN seen_at INTEGER",
        "ALTER TABLE links ADD COLUMN duration_s INTEGER",
        "ALTER TABLE links ADD COLUMN brand TEXT",
        "ALTER TABLE links ADD COLUMN creator_name TEXT",
        "ALTER TABLE pending ADD COLUMN extras TEXT",
        """CREATE TABLE removed_links(
  id INTEGER PRIMARY KEY, canonical_key TEXT NOT NULL, link TEXT NOT NULL, profiles TEXT NOT NULL DEFAULT '[]', removed_at INTEGER NOT NULL)""",
        "CREATE INDEX idx_removed_at ON removed_links(removed_at)",
    )
}
