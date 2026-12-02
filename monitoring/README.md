# 智能体日志与监控

管理员可在“日志”页面按记录创建时间（服务器时区，包含两端）和状态查询、分页。列表包含智能体执行记录和名称以 `__event_` 开头的创作回放事件，不返回 prompt 或输入输出内容。错误信息可能包含敏感内容，仅管理员可访问。

## 启用监控和邮件告警

1. 在项目根目录 `.env` 配置强密码 `GRAFANA_ADMIN_PASSWORD`，可选设置 `GRAFANA_ADMIN_USER` 和 `GRAFANA_PORT`。
2. 将 `monitoring/alertmanager.example.yml` 复制为 `monitoring/alertmanager.yml`，填入支持 STARTTLS 的 SMTP 服务、授权码和收件人。此文件已被忽略，不要提交或公开。若 SMTP 使用其他加密方式，请按 Alertmanager 文档调整配置。
3. 执行 `docker compose -f docker-compose.yml -f docker-compose.monitoring.yml up -d --build`。通过服务器本机 `http://127.0.0.1:3000` 访问 Grafana；远程使用 SSH 端口转发或自行配置受保护的代理。Prometheus、Alertmanager 和 Actuator 监控端口不映射到宿主机。
4. Grafana 自动加载 Prometheus 数据源和“沅笺 · 智能体监控”仪表盘。Prometheus 默认每 15 秒采集，至少两次采样后图表才有数据。
5. 验证真实通知：配置 SMTP 后触发足量执行失败，查看 Prometheus 规则与 Alertmanager 日志，并确认邮箱收到告警及恢复邮件。仅启动容器不代表邮件已送达。

## 口径和阈值

成功率是最近 15 分钟被 `@AgentExecution` 切面实际拦截的方法调用中成功的比例，不是整篇文章的完成率。方法正常返回计为成功、抛出异常计为失败；未经过 Spring 代理的调用、切面未覆盖的业务及创作事件不计入。计数器从进程启动后开始，重启会重置，Prometheus 的 `increase` 处理重置和采样估算；历史数据库日志不回填指标。

默认 15 分钟至少 10 次调用且成功率低于 90% 持续 2 分钟才告警；无调用或样本不足不告警。可修改 `alert-rules.yml` 中的窗口、样本量、阈值和摘要，然后重启 Prometheus。后端指标连续 2 分钟不可抓取也会告警。Alertmanager 按配置分组、重复通知，并在恢复时发送邮件。变更 Alertmanager 配置后重启服务。

监控 Compose 仅将管理端口接入内部 Docker 网络。生产环境还应限制该网络访问并保护 Grafana 凭据。单独运行后端时，默认 Actuator 仅暴露 health；启用 Prometheus 时请把管理端口限制在可信网络。

可使用与部署版本匹配的 Prometheus `promtool` 执行 `promtool test rules monitoring/alert-rules.test.yml`，验证成功率、样本量和指标不可用告警。
