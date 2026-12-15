package com.stashista.core.data

import java.io.File

/**
 * Builds a filled database with the real app code (StashistaDatabase) and made-up data. Rows touch every table.
 * Run it again only through [RegenerateFixturesTest]; after the first APK that keeps user data, v1.db is frozen.
 */
object FixtureBuilder {
    fun build(file: File) {
        val db = newDb(file)
        try {
            val t = 1_700_000_000_000L
            val sql = listOf(
                "INSERT INTO folders(path,parent_path,origin,created_at) VALUES('Products',NULL,'DEFAULT',$t),('Products/Shoes','Products','USER',$t),('Websites',NULL,'DEFAULT',$t),('Websites/example.com','Websites','AUTO',$t)",
                "INSERT INTO links(url,canonical_key,title,description,domain,category,folder_path,social_app,creator_id,price,original_price,in_cart,created_at,updated_at) VALUES" +
                    "('https://shop.example.com/red-shoe','shop.example.com/red-shoe','Red shoe','A made-up shoe','shop.example.com','PRODUCT','Products/Shoes',NULL,NULL,'₹1,299','₹1,999',1,$t,$t)," +
                    "('https://example.com/article','example.com/article','An article','Made-up text','example.com','WEBSITE','Websites/example.com',NULL,NULL,NULL,NULL,0,$t,$t)," +
                    "('https://video.example.org/watch/1','video.example.org/watch/1','A video','','video.example.org','SOCIAL','Websites',NULL,'video:someone',NULL,NULL,0,$t,$t)",
                "INSERT INTO link_tags(link_id,folder_path,source,created_at) VALUES(1,'Websites','USER',$t),(2,'Products','AI',$t)",
                "INSERT INTO pending(url,title,folder_path,added_at,attempts,last_error) VALUES('https://later.example.com/a',NULL,NULL,$t,1,'OFFLINE')",
                "INSERT INTO creators(id,platform,handle,display_name,profile_url,followers,bio_links,person_id,updated_at) VALUES('video:someone','video','someone','Some One','https://video.example.org/@someone',1200,'[\"https://example.com\"]',1,$t),('photo:someone','photo','someone',NULL,'https://photo.example.net/someone',NULL,'[]',1,$t)",
                "INSERT INTO creator_matches(a_id,b_id,strength,answer,updated_at) VALUES('photo:someone','video:someone','STRONG','YES',$t)",
                "INSERT INTO creator_sites(creator_id,url,domain,kind,added_by_user,checked_at) VALUES('video:someone','https://shop.example.com','shop.example.com','SHOP',0,$t)",
                "INSERT INTO site_prices(domain,min_price,max_price,currency,source,approximate,updated_at) VALUES('shop.example.com',299.0,4999.0,'INR','LOCAL',0,$t)",
                "INSERT INTO site_checks(domain,failures,last_failed_at,ai_checked_at) VALUES('bad.example.com',2,$t,NULL)",
                "INSERT INTO my_profiles(share_id,name,about,photo_file,created_at) VALUES('0123456789abcdef','Made-up profile','Some words',NULL,$t)",
                "INSERT INTO my_profile_links(profile_id,link_id,added_at) VALUES(1,1,$t),(1,2,$t)",
                "INSERT INTO saved_profiles(kind,share_id,owner_name,name,about,title,shared_on,received_at,photo_file) VALUES('PROFILE','fedcba9876543210','Friend','Friend list',NULL,'Friend list','2026-01-02',$t,NULL)",
                "INSERT INTO saved_folders(profile_id,path) VALUES(1,'Gifts')",
                "INSERT INTO saved_links(profile_id,url,title,description,category,folders,site_name,price_now,sold_out,image_url) VALUES(1,'https://gift.example.com/x','A gift','','PRODUCT','[\"Gifts\"]','Gift','₹499',0,NULL)",
                "INSERT INTO api_keys(provider,nickname,last4,secret_id,secret,enabled,sort_order,state,created_at) VALUES('groq','Test','1234','secret-1',x'00010203040506070809',1,0,'OK',$t)",
                "INSERT INTO api_key_rests(key_id,model,until) VALUES(1,'made-up-model',${t + 60_000})",
                "INSERT INTO ai_models(provider,models,checked_at) VALUES('groq','[\"made-up-model\"]',$t)",
                "INSERT INTO ai_cache(canonical_key,job,prompt_version,model,answer,created_at) VALUES('example.com/article','SORT',1,'made-up-model','{}',$t)",
                "INSERT INTO ai_usage(day,provider,requests,tokens) VALUES('2026-01-02','groq',3,900)",
                "INSERT INTO ai_queue(link_id,job,input,attempts,not_before,added_at) VALUES(2,'SORT','{}',0,0,$t)",
                "INSERT INTO personal_details(secret_id,secret,sort_order) VALUES('detail-1',x'0a0b0c0d',0)",
                "INSERT INTO history(url,title,visited_at) VALUES('https://example.com','Example',$t)",
                "INSERT INTO settings(name,value) VALUES('theme_mode','DARK')",
                "INSERT INTO import_journal(id,step,files) VALUES(1,'STARTED','[]')",
            )
            kotlinx.coroutines.runBlocking { db.write { d -> sql.forEach(d::execSQL) } }
            db.writableDatabase.rawQuery("PRAGMA wal_checkpoint(TRUNCATE)", null).use { it.moveToFirst() }
        } finally {
            db.close()
        }
    }
}
