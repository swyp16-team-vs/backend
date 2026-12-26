data "aws_caller_identity" "current" {}

data "aws_iam_policy_document" "k3s_rds_parameter_read" {
  statement {
    sid    = "ReadProductionRdsParameters"
    effect = "Allow"
    actions = [
      "ssm:GetParameter",
      "ssm:GetParameters",
      "ssm:GetParametersByPath",
    ]
    resources = [
      "arn:aws:ssm:${var.aws_region}:${data.aws_caller_identity.current.account_id}:parameter/${var.project_name}/${local.environment}/rds/*"
    ]
  }
}

resource "aws_iam_role_policy" "k3s_rds_parameter_read" {
  name   = "${local.name_prefix}-rds-parameter-read"
  role   = aws_iam_role.k3s.id
  policy = data.aws_iam_policy_document.k3s_rds_parameter_read.json
}

/*
# DEV/PROD MySQL 인증정보를 SecureString으로 저장하고 k3s EC2 Role에 읽기 권한을 부여합니다.
variable "mysql_ssm_username" {
  type        = string
  description = "MySQL 애플리케이션 사용자명"
  sensitive   = true
  ephemeral   = true
  nullable    = false

  validation {
    condition     = length(trimspace(var.mysql_ssm_username)) > 0
    error_message = "mysql_ssm_username은 비어 있을 수 없습니다."
  }
}

variable "mysql_ssm_password" {
  type        = string
  description = "MySQL 애플리케이션 사용자 비밀번호"
  sensitive   = true
  ephemeral   = true
  nullable    = false

  validation {
    condition     = length(trimspace(var.mysql_ssm_password)) > 0
    error_message = "mysql_ssm_password은 비어 있을 수 없습니다."
  }
}

variable "mysql_ssm_root_password" {
  type        = string
  description = "MySQL root 비밀번호"
  sensitive   = true
  ephemeral   = true
  nullable    = false

  validation {
    condition     = length(trimspace(var.mysql_ssm_root_password)) > 0
    error_message = "mysql_ssm_root_password은 비어 있을 수 없습니다."
  }
}

# Write-only 값은 State에서 비교할 수 없으므로 각 Parameter의 버전을 별도로 관리합니다.
variable "mysql_ssm_parameter_versions" {
  type        = map(number)
  description = "각 MySQL Parameter 값 변경을 반영하기 위한 버전 번호"
  default = {
    username      = 1
    password      = 1
    root_password = 1
  }

  validation {
    condition = (
      length(var.mysql_ssm_parameter_versions) == 3 &&
      contains(keys(var.mysql_ssm_parameter_versions), "username") &&
      contains(keys(var.mysql_ssm_parameter_versions), "password") &&
      contains(keys(var.mysql_ssm_parameter_versions), "root_password") &&
      alltrue([for version in values(var.mysql_ssm_parameter_versions) : version >= 1 && floor(version) == version])
    )
    error_message = "mysql_ssm_parameter_versions에는 username, password, root_password의 양의 정수 버전을 지정해야 합니다."
  }
}

locals {
  mysql_ssm_parameter_definitions = {
    username      = "username"
    password      = "password"
    root_password = "root-password"
  }

  # Ephemeral 값은 aws_ssm_parameter.value_wo에서만 사용합니다.
  mysql_ssm_parameter_values = {
    username      = var.mysql_ssm_username
    password      = var.mysql_ssm_password
    root_password = var.mysql_ssm_root_password
  }
}

resource "aws_ssm_parameter" "mysql_credentials" {
  for_each = local.mysql_ssm_parameter_definitions

  name             = "/${var.project_name}/${local.environment}/mysql/${each.value}"
  description      = "${local.environment} MySQL ${each.key} credential"
  type             = "SecureString"
  tier             = "Standard"
  key_id           = "alias/aws/ssm"
  value_wo         = local.mysql_ssm_parameter_values[each.key]
  value_wo_version = var.mysql_ssm_parameter_versions[each.key]
}

data "aws_caller_identity" "current" {}

data "aws_iam_policy_document" "k3s_mysql_parameter_read" {
  statement {
    sid    = "ReadEnvironmentMySQLParameters"
    effect = "Allow"
    actions = [
      "ssm:GetParameter",
      "ssm:GetParameters",
      "ssm:GetParametersByPath",
    ]
    resources = [
      "arn:aws:ssm:${var.aws_region}:${data.aws_caller_identity.current.account_id}:parameter/${var.project_name}/${local.environment}/mysql/*"
    ]
  }
}

resource "aws_iam_role_policy" "k3s_mysql_parameter_read" {
  name   = "${local.name_prefix}-mysql-parameter-read"
  role   = aws_iam_role.k3s.id
  policy = data.aws_iam_policy_document.k3s_mysql_parameter_read.json
}
*/
