package tvtp.node.routes

fun searchPage(page: Int?): Int {
    if (page == null || page < 1) return 1
    return page
}
