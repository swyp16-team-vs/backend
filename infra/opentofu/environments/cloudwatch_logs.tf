# PROD 애플리케이션 로그 그룹과 로그 전송 및 조회 IAM 정책을 정의합니다.

locals {
  application_log_group_names = {
    backend  = "/${var.project_name}/${local.environment}/backend"
    frontend = "/${var.project_name}/${local.environment}/frontend"
  }
}

# 애플리케이션별 로그를 분리하고 14일 후 만료합니다.
resource "aws_cloudwatch_log_group" "application" {
  for_each          = local.application_log_group_names
  name              = each.value
  retention_in_days = 14

  tags = {
    Name = each.value
  }
}

resource "aws_cloudwatch_log_group" "rds_error" {
  name              = "/aws/rds/instance/${var.rds_identifier}/error"
  retention_in_days = 14

  tags = {
    Name = "/aws/rds/instance/${var.rds_identifier}/error"
  }
}

# Fluent Bit이 기존 로그 그룹에 스트림을 만들고 로그 이벤트를 전송하도록 허용합니다.
data "aws_iam_policy_document" "k3s_cloudwatch_logs_write" {
  statement {
    sid       = "DescribeApplicationLogStreams"
    effect    = "Allow"
    actions   = ["logs:DescribeLogStreams"]
    resources = [for group in values(aws_cloudwatch_log_group.application) : group.arn]
  }

  statement {
    sid    = "WriteApplicationLogs"
    effect = "Allow"
    actions = [
      "logs:CreateLogStream",
      "logs:PutLogEvents",
    ]
    resources = [
      for group in values(aws_cloudwatch_log_group.application) : "${group.arn}:log-stream:*"
    ]
  }
}

resource "aws_iam_role_policy" "k3s_cloudwatch_logs_write" {
  name   = "${local.name_prefix}-cloudwatch-logs-write"
  role   = aws_iam_role.k3s.id
  policy = data.aws_iam_policy_document.k3s_cloudwatch_logs_write.json
}

# 운영자 로그 조회 정책은 별도의 IAM 사용자 또는 그룹에 연결합니다.
data "aws_iam_policy_document" "developer_cloudwatch_logs_readonly" {
  statement {
    sid    = "ReadApplicationLogs"
    effect = "Allow"
    actions = [
      "logs:DescribeLogStreams",
      "logs:FilterLogEvents",
      "logs:GetLogEvents",
      "logs:GetLogGroupFields",
      "logs:GetQueryResults",
      "logs:StartQuery",
    ]
    resources = concat(
      [for group in values(aws_cloudwatch_log_group.application) : group.arn],
      [for group in values(aws_cloudwatch_log_group.application) : "${group.arn}:log-stream:*"]
    )
  }

  statement {
    sid    = "ViewGroupsAndInsightsResults"
    effect = "Allow"
    actions = [
      "logs:DescribeLogGroups",
      "logs:DescribeQueries",
      "logs:StopQuery",
    ]
    resources = ["*"]
  }
}

resource "aws_iam_policy" "developer_cloudwatch_logs_readonly" {
  name        = "${local.name_prefix}-cloudwatch-logs-readonly"
  description = "Read PROD application CloudWatch Logs and Logs Insights results"
  policy      = data.aws_iam_policy_document.developer_cloudwatch_logs_readonly.json

  tags = {
    Name = "${local.name_prefix}-cloudwatch-logs-readonly"
  }
}

output "developer_cloudwatch_logs_readonly_policy_arn" {
  description = "개발자 IAM 사용자 또는 그룹에 연결할 CloudWatch Logs 읽기 전용 정책 ARN"
  value       = aws_iam_policy.developer_cloudwatch_logs_readonly.arn
}
