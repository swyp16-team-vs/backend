# 공용 VPC 및 Internet Gateway에 필요한 입력과 공통 태그입니다.
variable "project_name" {
  type        = string
  description = "공용 AWS 리소스의 프로젝트 이름"
  default     = "swypvs"
}

variable "aws_region" {
  type        = string
  description = "공용 네트워크 AWS 리전"
  default     = "ap-northeast-2"
}

variable "vpc_cidr" {
  type        = string
  description = "DEV/PROD 공용 VPC IPv4 CIDR"
  validation {
    condition     = can(cidrnetmask(var.vpc_cidr))
    error_message = "vpc_cidr은 올바른 IPv4 CIDR이어야 합니다."
  }
}

locals {
  default_tags = {
    Project     = var.project_name
    Environment = "common"
    ManagedBy   = "OpenTofu"
  }
}

## oidc_provider 기존에 존재하는지 확인
variable "use_existing_github_oidc_provider" {
  description = "Whether to use an existing GitHub OIDC Provider"
  type        = bool
  default     = false
}

# Permission Set을 연결할 AWS 계정 ID입니다. 생략하면 OpenTofu 실행 자격 증명의 계정을 사용합니다.
variable "identity_center_target_account_id" {
  type        = string
  description = "개발자 로그 조회 Permission Set을 할당할 AWS 계정 ID"
  default     = null
  nullable    = true

  validation {
    condition     = var.identity_center_target_account_id == null ? true : can(regex("^[0-9]{12}$", var.identity_center_target_account_id))
    error_message = "identity_center_target_account_id는 12자리 AWS 계정 ID여야 합니다."
  }
}

# 별칭을 Identity Center에 이미 등록된 UserName에 연결합니다.
# 실제 사용자 식별값은 민감 입력으로 취급하고 Git 추적 대상 tfvars에 기록하지 않습니다.
variable "developer_user_names" {
  type        = map(string)
  description = "별칭별 기존 IAM Identity Center UserName. 신규 사용자를 생성하지 않습니다."
  sensitive   = true
  default     = {}

  validation {
    condition     = alltrue([for user_name in values(var.developer_user_names) : trimspace(user_name) != ""])
    error_message = "developer_user_names의 UserName은 빈 문자열일 수 없습니다."
  }
}

# 장애 알림과 월간 예산 알림을 받을 별칭별 이메일입니다.
# 실제 이메일은 Git 추적 대상이 아닌 common.tfvars에 입력합니다.
variable "alert_email_addresses" {
  type        = map(string)
  description = "별칭별 장애 및 비용 알림 이메일 주소"
  sensitive   = true

  validation {
    condition = (
      length(var.alert_email_addresses) > 0 &&
      length(var.alert_email_addresses) <= 10 &&
      alltrue([for address in values(var.alert_email_addresses) : can(regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$", address))])
    )
    error_message = "alert_email_addresses에는 올바른 이메일 주소를 1~10개 지정해야 합니다."
  }
}

# 계정 전체 월간 비용 예산(USD)입니다. 금액은 운영자가 common.tfvars에서 결정합니다.
variable "monthly_budget_limit_usd" {
  type        = number
  description = "계정 전체 월간 비용 예산(USD)"

  validation {
    condition     = var.monthly_budget_limit_usd > 0
    error_message = "monthly_budget_limit_usd는 0보다 커야 합니다."
  }
}
