variable "project_name" {
  type        = string
  description = "AWS 리소스 Name 및 공통 태그에 사용하는 프로젝트 식별자"
  default     = "swypvs"

  validation {
    condition     = can(regex("^[a-z0-9][a-z0-9-]{1,30}$", var.project_name))
    error_message = "project_name은 소문자, 숫자, 하이픈으로 구성해야 합니다."
  }
}

variable "aws_region" {
  type        = string
  description = "AWS 리전"
  default     = "ap-northeast-2"
}

variable "availability_zone" {
  type        = string
  description = "두 Subnet과 EC2가 함께 사용할 ap-northeast-2 가용 영역"

  validation {
    condition     = can(regex("^ap-northeast-2[a-z]$", var.availability_zone))
    error_message = "availability_zone은 ap-northeast-2의 가용 영역이어야 합니다."
  }
}

variable "ubuntu_ami_id" {
  type        = string
  description = "검증된 Canonical Ubuntu Server 24.04 LTS amd64 AMI ID"

  validation {
    condition     = can(regex("^ami-[0-9a-f]{8,17}$", var.ubuntu_ami_id))
    error_message = "ubuntu_ami_id에 확인된 AMI ID를 지정해야 합니다."
  }
}

# DEV/PROD에서 공통으로 사용할 VPC의 IPv4 주소 범위입니다.
# 이 환경의 NAT/Nginx EC2가 배치되는 Public Subnet의 IPv4 주소 범위입니다.
variable "public_subnet_cidr" {
  type        = string
  description = "NAT/Nginx EC2를 배치할 Public Subnet CIDR"

  validation {
    condition     = can(cidrnetmask(var.public_subnet_cidr)) && try(tonumber(split("/", var.public_subnet_cidr)[1]) >= 16 && tonumber(split("/", var.public_subnet_cidr)[1]) <= 28, false)
    error_message = "public_subnet_cidr은 올바른 IPv4 CIDR이어야 합니다."
  }
}

# 이 환경의 k3s EC2가 배치되는 Private Subnet의 IPv4 주소 범위입니다.
variable "private_subnet_cidr" {
  type        = string
  description = "k3s EC2를 배치할 Private Subnet CIDR"

  validation {
    condition     = can(cidrnetmask(var.private_subnet_cidr)) && try(tonumber(split("/", var.private_subnet_cidr)[1]) >= 16 && tonumber(split("/", var.private_subnet_cidr)[1]) <= 28, false)
    error_message = "private_subnet_cidr은 올바른 IPv4 CIDR이어야 합니다."
  }
}

variable "db_subnet_a_cidr" {
  type        = string
  description = "PROD RDS DB Subnet Group의 ap-northeast-2a IPv4 CIDR"

  validation {
    condition     = can(cidrnetmask(var.db_subnet_a_cidr)) && try(tonumber(split("/", var.db_subnet_a_cidr)[1]) >= 16 && tonumber(split("/", var.db_subnet_a_cidr)[1]) <= 28, false)
    error_message = "db_subnet_a_cidr은 올바른 IPv4 CIDR이어야 합니다."
  }
}

variable "db_subnet_a_availability_zone" {
  type        = string
  description = "PROD RDS DB Subnet A의 ap-northeast-2 가용 영역"

  validation {
    condition     = can(regex("^ap-northeast-2[a-z]$", var.db_subnet_a_availability_zone))
    error_message = "db_subnet_a_availability_zone은 ap-northeast-2의 가용 영역이어야 합니다."
  }
}

variable "db_subnet_c_cidr" {
  type        = string
  description = "PROD RDS DB Subnet Group의 ap-northeast-2c IPv4 CIDR"

  validation {
    condition     = can(cidrnetmask(var.db_subnet_c_cidr)) && try(tonumber(split("/", var.db_subnet_c_cidr)[1]) >= 16 && tonumber(split("/", var.db_subnet_c_cidr)[1]) <= 28, false)
    error_message = "db_subnet_c_cidr은 올바른 IPv4 CIDR이어야 합니다."
  }
}

variable "db_subnet_c_availability_zone" {
  type        = string
  description = "PROD RDS DB Subnet C의 ap-northeast-2 가용 영역"

  validation {
    condition = (
      can(regex("^ap-northeast-2[a-z]$", var.db_subnet_c_availability_zone)) &&
      var.db_subnet_c_availability_zone != var.db_subnet_a_availability_zone
    )
    error_message = "db_subnet_c_availability_zone은 ap-northeast-2의 다른 가용 영역이어야 합니다."
  }
}

variable "nat_instance_type" {
  type        = string
  description = "Public Subnet NAT/Nginx EC2 인스턴스 타입"
  default     = "t3.small"
}

variable "k3s_instance_type" {
  type        = string
  description = "Private Subnet k3s EC2 인스턴스 타입"
  default     = "t3.medium"
}

variable "enable_cloudwatch_alarms" {
  description = "Whether to create CloudWatch alarms for the PROD environment"
  type        = bool
  default     = false
}

variable "rds_identifier" {
  type        = string
  description = "PROD RDS DB instance identifier"
}

variable "rds_engine_version" {
  type        = string
  description = "MySQL engine version for PROD RDS"
}

variable "rds_instance_class" {
  type        = string
  description = "PROD RDS DB instance class"
}

variable "rds_allocated_storage" {
  type        = number
  description = "Initial PROD RDS storage size in GiB"
}

variable "rds_max_allocated_storage" {
  type        = number
  description = "Maximum autoscaled PROD RDS storage size in GiB"
}

variable "rds_db_name" {
  type        = string
  description = "Initial database name for PROD RDS"
}

variable "rds_master_username" {
  type        = string
  description = "Master username managed by Amazon RDS"
}

variable "rds_backup_retention_period" {
  type        = number
  description = "Automated backup retention period for PROD RDS in days"
}

variable "internet_cidr" {
  type        = string
  description = "인터넷 기본 경로 및 아웃바운드 규칙에 사용할 IPv4 CIDR"

  validation {
    condition     = can(cidrnetmask(var.internet_cidr))
    error_message = "internet_cidr은 올바른 IPv4 CIDR이어야 합니다."
  }
}

variable "nginx_http_port" {
  type        = number
  description = "NAT/Nginx EC2의 HTTP 인바운드 포트"

  validation {
    condition     = var.nginx_http_port >= 1 && var.nginx_http_port <= 65535
    error_message = "nginx_http_port는 1~65535 범위여야 합니다."
  }
}

variable "nginx_https_port" {
  type        = number
  description = "NAT/Nginx EC2의 HTTPS 인바운드 포트"

  validation {
    condition     = var.nginx_https_port >= 1 && var.nginx_https_port <= 65535
    error_message = "nginx_https_port는 1~65535 범위여야 합니다."
  }
}
variable "k3s_nodeport_tcp_ports" {
  type        = set(number)
  description = "NAT/Nginx EC2에서만 접근을 허용할 k3s TCP NodePort 목록"
  default     = []

  validation {
    condition     = alltrue([for port in var.k3s_nodeport_tcp_ports : port >= 30000 && port <= 32767])
    error_message = "TCP NodePort는 30000~32767 범위여야 합니다."
  }
}

variable "k3s_nodeport_udp_ports" {
  type        = set(number)
  description = "NAT/Nginx EC2에서만 접근을 허용할 k3s UDP NodePort 목록"
  default     = []

  validation {
    condition     = alltrue([for port in var.k3s_nodeport_udp_ports : port >= 30000 && port <= 32767])
    error_message = "UDP NodePort는 30000~32767 범위여야 합니다."
  }
}

locals {
  environment = "prod"
  name_prefix = "${var.project_name}-${local.environment}"

  canonical_ami_owner_id = "099720109477"

  default_tags = {
    Project     = var.project_name
    Environment = local.environment
    ManagedBy   = "OpenTofu"
  }

  ecr_repository_names = {
    frontend = "${local.name_prefix}-frontend"
    backend  = "${local.name_prefix}-backend"
  }

  ssm_agent_user_data = <<-EOT
    #!/usr/bin/env bash
    set -euo pipefail

    if command -v snap >/dev/null 2>&1 && snap list amazon-ssm-agent >/dev/null 2>&1; then
      snap start amazon-ssm-agent
    elif systemctl cat amazon-ssm-agent.service >/dev/null 2>&1; then
      systemctl enable --now amazon-ssm-agent.service
    else
      echo "SSM Agent is not installed in the selected Canonical AMI." >&2
      exit 1
    fi
  EOT
}


## ci/cd role
variable "github_repositories" {
  description = "연동할 GitHub Organization/Repository 이름"
  type        = map(string)
}

variable "github_branch" {
  description = "GitHub Actions OIDC 인증을 허용할 브랜치"
  type        = string
}

# GitHub Organization 고유 ID
variable "github_owner_id" {
  description = "GitHub Organization ID"
  type        = string
}

# GitHub Repository별 고유 ID
variable "github_repository_ids" {
  description = "GitHub Repository IDs for OIDC"
  type        = map(string)
}

#cloaudflare ip 만 허용
variable "cloudflare_ipv4_cidrs" {
  description = "Cloudflare official IPv4 CIDR ranges"
  type        = list(string)

  default = [
    "173.245.48.0/20",
    "103.21.244.0/22",
    "103.22.200.0/22",
    "103.31.4.0/22",
    "141.101.64.0/18",
    "108.162.192.0/18",
    "190.93.240.0/20",
    "188.114.96.0/20",
    "197.234.240.0/22",
    "198.41.128.0/17",
    "162.158.0.0/15",
    "104.16.0.0/13",
    "104.24.0.0/14",
    "172.64.0.0/13",
    "131.0.72.0/22"
  ]
}
