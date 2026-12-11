# DEV/PROD 공용 예정 VPC와 DEV 네트워크 경계 및 접근 규칙을 정의합니다.
# 공용 리소스의 현재 State 소유권은 기존 DEV Root Module 구조를 따릅니다.

# DEV/PROD에서 함께 사용할 VPC입니다.
resource "aws_subnet" "public" {
  vpc_id                  = data.terraform_remote_state.common.outputs.vpc_id
  cidr_block              = var.public_subnet_cidr
  availability_zone       = var.availability_zone
  map_public_ip_on_launch = false

  tags = {
    Name = "${local.name_prefix}-public-subnet"
    Tier = "public"
  }
}

# k3s Node가 위치하며 외부 경로를 NAT Instance로 보내는 Private Subnet입니다.
resource "aws_subnet" "private" {
  vpc_id                  = data.terraform_remote_state.common.outputs.vpc_id
  cidr_block              = var.private_subnet_cidr
  availability_zone       = var.availability_zone
  map_public_ip_on_launch = false

  tags = {
    Name = "${local.name_prefix}-private-subnet"
    Tier = "private"
  }
}

# 향후 PROD와 공유할 예정인 Internet Gateway입니다.
resource "aws_route_table" "public" {
  vpc_id = data.terraform_remote_state.common.outputs.vpc_id

  tags = {
    Name = "${local.name_prefix}-public-rt"
  }
}

resource "aws_route" "public_internet" {
  route_table_id         = aws_route_table.public.id
  destination_cidr_block = var.internet_cidr
  gateway_id             = data.terraform_remote_state.common.outputs.internet_gateway_id
}

resource "aws_route_table_association" "public" {
  subnet_id      = aws_subnet.public.id
  route_table_id = aws_route_table.public.id
}

# Private Subnet의 기본 외부 경로를 NAT Instance ENI로 전달합니다.
resource "aws_route_table" "private" {
  vpc_id = data.terraform_remote_state.common.outputs.vpc_id

  tags = {
    Name = "${local.name_prefix}-private-rt"
  }
}

resource "aws_route" "private_nat" {
  route_table_id         = aws_route_table.private.id
  destination_cidr_block = var.internet_cidr
  network_interface_id   = aws_instance.nat.primary_network_interface_id
}

resource "aws_route_table_association" "private" {
  subnet_id      = aws_subnet.private.id
  route_table_id = aws_route_table.private.id
}

# Private CIDR의 NAT 전달과 승인된 CIDR의 HTTP/HTTPS 인바운드를 허용합니다.
resource "aws_security_group" "nat" {
  name        = "${local.name_prefix}-nat-sg"
  description = "NAT forwarding and optional public Nginx ingress"
  vpc_id      = data.terraform_remote_state.common.outputs.vpc_id

  ingress {
    description = "Forward traffic from the private subnet"
    from_port   = 0
    to_port     = 0
    protocol    = "-1"
    cidr_blocks = [var.private_subnet_cidr]
  }
  dynamic "ingress" {
    for_each = toset(var.cloudflare_ipv4_cidrs)

    content {
      description = "HTTP from configured CIDRs"
      from_port   = var.nginx_http_port
      to_port     = var.nginx_http_port
      protocol    = "tcp"
      cidr_blocks = [ingress.value]
    }
  }

  dynamic "ingress" {
    for_each = toset(var.cloudflare_ipv4_cidrs)

    content {
      description = "HTTPS from configured CIDRs"
      from_port   = var.nginx_https_port
      to_port     = var.nginx_https_port
      protocol    = "tcp"
      cidr_blocks = [ingress.value]
    }
  }
  egress {
    description = "Outbound internet and NAT traffic"
    from_port   = 0
    to_port     = 0
    protocol    = "-1"
    cidr_blocks = [var.internet_cidr]
  }

  tags = {
    Name = "${local.name_prefix}-nat-sg"
  }
}

# 설정된 NodePort만 NAT Security Group에서 전달하도록 허용합니다.
resource "aws_security_group" "k3s" {
  name        = "${local.name_prefix}-k3s-sg"
  description = "Private k3s NodePort ingress from NAT/Nginx only"
  vpc_id      = data.terraform_remote_state.common.outputs.vpc_id

  dynamic "ingress" {
    for_each = var.k3s_nodeport_tcp_ports

    content {
      description     = "TCP NodePort from NAT/Nginx"
      from_port       = ingress.value
      to_port         = ingress.value
      protocol        = "tcp"
      security_groups = [aws_security_group.nat.id]
    }
  }

  dynamic "ingress" {
    for_each = var.k3s_nodeport_udp_ports

    content {
      description     = "UDP NodePort from NAT/Nginx"
      from_port       = ingress.value
      to_port         = ingress.value
      protocol        = "udp"
      security_groups = [aws_security_group.nat.id]
    }
  }

  egress {
    description = "Outbound through the private subnet NAT route"
    from_port   = 0
    to_port     = 0
    protocol    = "-1"
    cidr_blocks = [var.internet_cidr]
  }

  tags = {
    Name = "${local.name_prefix}-k3s-sg"
  }
}
