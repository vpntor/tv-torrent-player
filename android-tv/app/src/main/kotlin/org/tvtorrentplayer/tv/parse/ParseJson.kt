package org.tvtorrentplayer.tv.parse

object ParseJson {
    fun extractObject(text: String): String {
        val fenced = Regex("```(?:json)?\\s*([\\s\\S]*?)```", RegexOption.IGNORE_CASE).find(text)
        val body = fenced?.groupValues?.getOrNull(1) ?: text
        val start = body.indexOf('{')
        val end = body.lastIndexOf('}')
        if (start < 0 || end <= start) error("model output has no JSON object")
        return body.substring(start, end + 1)
    }

    fun searchPrompt(query: String, rows: List<Pair<String, String>>): String {
        val listed = rows.joinToString(",\n") { (url, title) ->
            """{"url":${ParseModelRequest.jsonString(url)},"title_raw":${ParseModelRequest.jsonString(title.take(300))}}"""
        }
        return """
            You parse RuTracker search rows into one film per work.
            Return one JSON object and nothing else, using the same film_key shape as the v3 parser:
            {"rows":[{"url":"...","film_key":"...","titles":["short name"],"year":1999,"confidence":0.0}]}
            Rules:
            - One output row per input url. Do not invent urls.
            - film_key is tt plus 7 or 8 digits, written in lowercase, when the title contains that id. Then append the season suffix below. Example: tt0944947|S01-S08.
            - Otherwise film_key is the normalized primary title, a vertical bar, the year token, then the season suffix.
            - The primary title is the left side of the first slash that splits two titles. A slash inside brackets, or a fraction such as 8 1/2, is not a split. A parenthesis that is not a four-digit year is a second title, not part of the key, so "Иди и смотри (Элем Климов) [1985]" is "иди и смотри|1985". Normalize the primary title: lowercase, ё to е, drop quality tags and punctuation.
            - A year in square brackets beats a year inside the title. "2001 год: Космическая одиссея [1968]" ends with |1968, not |2001. "Бегущий по лезвию 2049 [2017]" ends with |2017. When the brackets hold the release year, 2001, 2010, and 2049 stay in the title.
            - A year range such as [2011-2019] is not a release year. Neither edge becomes the year.
            - A season range is |S01-S08, with both numbers zero-padded to two digits, and it is not season 1. "Сезон: 1-8" beside a year range is "игра престолов|S01-S08". A season range beside one bracket year keeps that year: |2011|S01-S08. One season with a release year is |2013|S03, as in "игра престолов|2013|S03". One season and one episode is |S02E05. A season range does not need a year. One season with no year and no tt id gets no season suffix.
            - 3D is an edition. Drop 3D, 3Д, and "в 3D" / "в 3Д" from the key. "Холодное сердце 3D [2013]" uses the same key as the title without 3D. A glued 3Д is that edition, so "Челюсти 3Д [1983]" is "челюсти|1983", while "Челюсти 3 [1983]" keeps the 3.
            - Part words fold to a number. "часть вторая" and "часть II" become "часть 2", so "Дюна: Часть вторая" starts "дюна часть 2|". Standalone II, III, IV, VI, VII, VIII, and IX fold the same way, so "Рокки II" matches "Рокки 2". 4.0 folds to 4. Standalone I, V, and X stay words.
            - A multi-film pack uses year+year. Several films on one row, with bracket years more than one year apart, keep the first title and join those years with +, as in "чужой против хищника|2004+2007". Do not collapse the pack to the first title or the first year. year is an integer: the single release year, or the first bracket year of a pack, or null when the only years are a range. Do not put the plus-joined token in year.
            - If there is no tt id, no release year, and no season range, film_key is ungrouped: and the numeric topic id from t= in the url.
            - Do not join different films that only share a short name.
            - titles are the names on the row, not the normalized key.
            - confidence is a number from 0 to 1. Use below 0.6 when unsure.
            Query: ${query.take(200)}
            Rows:
            [$listed]
        """.trimIndent()
    }

    fun pagePrompt(url: String, title: String, firstPost: String): String {
        return """
            You normalize one RuTracker release post into JSON. Return one JSON object and nothing else.
            Required keys: url, clean_title, year, content_type, quality_tags, video_codec, language, raw_extra.
            clean_title is the film name without quality tags. year is the release year or null.
            quality_tags is an array of strings. raw_extra is an object for facts that do not fit the other keys.
            Series: read seasons and episodes from the title and from file names in the post.
            A season pack is one torrent with many files, still one JSON object.
            Do not invent a duration. One episode duration only when the page states that one episode's length. A season length is not an episode duration.
            Do not invent episode numbers. Do not collapse a multi-season pack into one episode.
            When the page names seasons or episodes, put them in raw_extra.series as
            {"seasons":[{"season":1,"episodes":[{"episode":1,"episode_end":null,"file":"name as written"}]}]}.
            A range in one file uses episode and episode_end. season is null only for extras with no season.
            Omit raw_extra.series for a movie.
            Do not include passwords, cookies, or session tokens.
            url: $url
            title: ${title.take(300)}
            first post:
            ${firstPost.take(12_000)}
        """.trimIndent()
    }
}
