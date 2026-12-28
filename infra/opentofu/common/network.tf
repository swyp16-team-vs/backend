# DEV/PROD가 공유하는 VPC와 Internet Gateway만 관리합니다.
resource "aws_vpc" "main" {
  cidr_block           = var.vpc_cidr
  enable_dns_support   = true
  enable_dns_hostnames = true

  tags = { Name = "${var.project_name}-vpc" }

  lifecycle {
    # 공용 VPC는 default Workspace에서만 만들고 삭제를 방지합니다.
    precondition {
      condition     = terraform.workspace == "default"
      error_message = "Common Root Module은 default Workspace에서만 사용할 수 있습니다."
    }
    prevent_destroy = true
  }
}

resource "aws_internet_gateway" "main" {
  vpc_id = aws_vpc.main.id
  tags   = { Name = "${var.project_name}-igw" }

  lifecycle {
    # 공용 IGW는 default Workspace에서만 만들고 삭제를 방지합니다.
    precondition {
      condition     = terraform.workspace == "default"
      error_message = "Common Root Module은 default Workspace에서만 사용할 수 있습니다."
    }
    prevent_destroy = true
  }
}
