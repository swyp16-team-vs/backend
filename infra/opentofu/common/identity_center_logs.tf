# 기존 IAM Identity Center에 개발자 그룹과 DEV CloudWatch 로그 조회 권한을 구성합니다.
# Common State에서 관리하여 DEV 환경과 접근 권한의 수명을 분리합니다.

# 기존 IAM Identity Center 및 AWS 계정 정보 조회
data "aws_ssoadmin_instances" "current" {}
data "aws_caller_identity" "current" {}
data "aws_partition" "current" {}

locals {
  identity_center_instance_arn = tolist(data.aws_ssoadmin_instances.current.arns)[0]
  identity_store_id            = tolist(data.aws_ssoadmin_instances.current.identity_store_ids)[0]

  identity_center_target_account_id = coalesce(
    var.identity_center_target_account_id,
    data.aws_caller_identity.current.account_id
  )

  # 조회를 허용할 DEV 애플리케이션 Log Group
  developer_log_group_arns = [
    for service in ["backend", "frontend", "mysql"] :
    "arn:${data.aws_partition.current.partition}:logs:${var.aws_region}:${local.identity_center_target_account_id}:log-group:/${var.project_name}/dev/${service}"
  ]

  # 조회를 허용할 Log Stream
  developer_log_stream_arns = [
    for log_group_arn in local.developer_log_group_arns :
    "${log_group_arn}:log-stream:*"
  ]
}

# 기존 Identity Center 개발자 사용자 조회
# 신규 사용자를 생성하지 않습니다.
data "aws_identitystore_user" "developer" {
  for_each = toset(nonsensitive(keys(var.developer_user_names)))

  identity_store_id = local.identity_store_id

  alternate_identifier {
    unique_attribute {
      attribute_path  = "userName"
      attribute_value = var.developer_user_names[each.key]
    }
  }
}

# 개발자 그룹 생성
resource "aws_identitystore_group" "developers" {
  identity_store_id = local.identity_store_id
  display_name      = "${var.project_name}-developers"
  description       = "개발 환경 CloudWatch 애플리케이션 로그 조회 그룹"
}

# 기존 개발자를 그룹에 추가
resource "aws_identitystore_group_membership" "developer" {
  for_each = data.aws_identitystore_user.developer

  identity_store_id = local.identity_store_id
  group_id          = aws_identitystore_group.developers.group_id
  member_id         = each.value.user_id
}

# 개발자용 CloudWatch Logs 조회 정책
data "aws_iam_policy_document" "developer_cloudwatch_logs_readonly" {

  # Log Group 목록 및 저장된 Logs Insights 쿼리 조회
  statement {
    sid    = "ListLogGroupsAndQueries"
    effect = "Allow"

    actions = [
      "logs:DescribeLogGroups",
      "logs:DescribeQueryDefinitions",
    ]

    # AWS IAM 명세상 리소스 단위 제한이 불가능합니다.
    resources = ["*"]

    condition {
      test     = "StringEquals"
      variable = "aws:RequestedRegion"
      values   = [var.aws_region]
    }
  }

  # DEV Log Group 조회 및 Logs Insights 실행
  statement {
    sid    = "ReadDevApplicationLogGroups"
    effect = "Allow"

    actions = [
      "logs:DescribeLogStreams",
      "logs:FilterLogEvents",
      "logs:GetLogGroupFields",
      "logs:GetLogRecord",
      "logs:GetQueryResults",
      "logs:StartQuery",
    ]

    resources = local.developer_log_group_arns
  }

  # DEV Log Stream의 실제 로그 이벤트 조회
  statement {
    sid    = "ReadDevApplicationLogStreams"
    effect = "Allow"

    actions = [
      "logs:GetLogEvents",
    ]

    resources = local.developer_log_stream_arns
  }
}

# 개발자 로그 조회용 Permission Set
resource "aws_ssoadmin_permission_set" "developer_cloudwatch_logs_readonly" {
  name             = "SwypvsDevLogsReadOnly"
  description      = "Read-only access to DEV CloudWatch Logs and Logs Insights"
  instance_arn     = local.identity_center_instance_arn
  session_duration = "PT4H"

  tags = {
    Name = "SwypvsDevLogsReadOnly"
  }
}

# Permission Set에 CloudWatch Logs 조회 정책 연결
resource "aws_ssoadmin_permission_set_inline_policy" "developer_cloudwatch_logs_readonly" {
  instance_arn       = local.identity_center_instance_arn
  permission_set_arn = aws_ssoadmin_permission_set.developer_cloudwatch_logs_readonly.arn

  inline_policy = data.aws_iam_policy_document.developer_cloudwatch_logs_readonly.json
}

# 개발자 그룹에 Permission Set 및 AWS 계정 할당
resource "aws_ssoadmin_account_assignment" "developer_cloudwatch_logs_readonly" {
  instance_arn       = local.identity_center_instance_arn
  permission_set_arn = aws_ssoadmin_permission_set.developer_cloudwatch_logs_readonly.arn
  principal_id       = aws_identitystore_group.developers.group_id
  principal_type     = "GROUP"
  target_id          = local.identity_center_target_account_id
  target_type        = "AWS_ACCOUNT"

  depends_on = [
    aws_ssoadmin_permission_set_inline_policy.developer_cloudwatch_logs_readonly
  ]
}