package tvtp.node.util

class ApiException(
    val httpStatus: Int,
    val code: String,
    override val message: String,
    val retryable: Boolean,
) : Exception(message)
