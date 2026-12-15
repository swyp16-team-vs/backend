# 공통 장애 알림 SNS와 계정 전체 월간 비용 예산을 관리합니다.

data "aws_iam_policy_document" "infra_alerts_topic" {
  statement {
    sid       = "AllowCloudWatchAlarmsToPublish"
    effect    = "Allow"
    actions   = ["sns:Publish"]
    resources = [aws_sns_topic.infra_alerts.arn]

    principals {
      type        = "Service"
      identifiers = ["cloudwatch.amazonaws.com"]
    }

    condition {
      test     = "StringEquals"
      variable = "aws:SourceAccount"
      values   = [data.aws_caller_identity.current.account_id]
    }

    condition {
      test     = "ArnLike"
      variable = "aws:SourceArn"
      values   = ["arn:${data.aws_partition.current.partition}:cloudwatch:${var.aws_region}:${data.aws_caller_identity.current.account_id}:alarm:${var.project_name}-*"]
    }
  }
}

# 공용 Workspace에서 Standard SNS Topic을 생성합니다.
resource "aws_sns_topic" "infra_alerts" {
  name = "${var.project_name}-infra-alerts"

  tags = {
    Name = "${var.project_name}-infra-alerts"
  }

  lifecycle {
    precondition {
      condition     = terraform.workspace == "default"
      error_message = "공통 장애 알림 Topic은 Common default Workspace에서만 관리합니다."
    }
  }
}

resource "aws_sns_topic_policy" "infra_alerts" {
  arn    = aws_sns_topic.infra_alerts.arn
  policy = data.aws_iam_policy_document.infra_alerts_topic.json
}

# for_each 키는 비민감 별칭이며, 구독 주소 값은 민감 변수에서만 읽습니다.
resource "aws_sns_topic_subscription" "infra_alerts_email" {
  for_each = toset(nonsensitive(keys(var.alert_email_addresses)))

  topic_arn = aws_sns_topic.infra_alerts.arn
  protocol  = "email"
  endpoint  = var.alert_email_addresses[each.key]
}

locals {
  monthly_budget_notifications = {
    actual_50 = {
      threshold         = 50
      notification_type = "ACTUAL"
    }
    actual_80 = {
      threshold         = 80
      notification_type = "ACTUAL"
    }
    actual_100 = {
      threshold         = 100
      notification_type = "ACTUAL"
    }
    forecasted_100 = {
      threshold         = 100
      notification_type = "FORECASTED"
    }
  }
}

# 알림만 사용하는 계정 전체 월간 COST 예산입니다. Budget Actions는 구성하지 않습니다.
resource "aws_budgets_budget" "monthly_account_cost" {
  name         = "${var.project_name}-monthly-account-cost"
  budget_type  = "COST"
  time_unit    = "MONTHLY"
  limit_amount = tostring(var.monthly_budget_limit_usd)
  limit_unit   = "USD"
  account_id   = data.aws_caller_identity.current.account_id

  lifecycle {
    precondition {
      condition     = terraform.workspace == "default"
      error_message = "계정 전체 비용 예산은 Common default Workspace에서만 관리합니다."
    }
  }

  dynamic "notification" {
    for_each = local.monthly_budget_notifications

    content {
      comparison_operator        = "GREATER_THAN"
      threshold                  = notification.value.threshold
      threshold_type             = "PERCENTAGE"
      notification_type          = notification.value.notification_type
      subscriber_email_addresses = values(var.alert_email_addresses)
    }
  }
}
