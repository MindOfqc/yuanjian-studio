# 图片缓存和优惠码

图片生成或搜索成功并上传 COS 后，将 URL 按来源、实际搜索词或提示词、图片类型、宽高比和风格缓存到 Redis 30 天。相同参数再次请求时复用图片；失败结果和随机降级图片不会缓存。带原图 URL 的图改图请求不使用共享缓存。Redis 不可用时继续正常生成。

会员结账页面支持 Stripe Promotion Code。在 Stripe Dashboard 创建优惠券并为其创建可用的推广码后，用户可以在 Stripe 结账页面输入。有效期、使用次数和适用限制由 Stripe 校验。支付记录在付款完成后保存 Stripe 返回的实付金额；待支付订单显示原价。100% 折扣的订单不会产生 PaymentIntent，不能通过现有 Stripe 退款接口退款。

支付功能需要正确配置 Stripe 密钥、回调地址和 Webhook；部署后订阅 checkout.session.completed 和 checkout.session.async_payment_succeeded。用户可从个人菜单进入支付记录。
