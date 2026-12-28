# Common VPC/IGW를 참조하고 PROD 전용 네트워크 경계 및 접근 규칙을 정의합니다.

# PROD Public Subnet입니다.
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

# PROD k3s Node가 위치하며 외부 경로를 PROD NAT Instance로 보내는 Private Subnet입니다.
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

# RDS DB Subnet Group에서 사용할 PROD 전용 Private Subnet입니다.
resource "aws_subnet" "db_private_a" {
  vpc_id                  = data.terraform_remote_state.common.outputs.vpc_id
  cidr_block              = var.db_subnet_a_cidr
  availability_zone       = var.db_subnet_a_availability_zone
  map_public_ip_on_launch = false

  tags = {
    Name = "${local.name_prefix}-db-private-a-subnet"
    Tier = "database"
  }
}

resource "aws_subnet" "db_private_c" {
  vpc_id                  = data.terraform_remote_state.common.outputs.vpc_id
  cidr_block              = var.db_subnet_c_cidr
  availability_zone       = var.db_subnet_c_availability_zone
  map_public_ip_on_launch = false

  tags = {
    Name = "${local.name_prefix}-db-private-c-subnet"
    Tier = "database"
  }
}

# PROD Public Subnet은 기존 Common Internet Gateway를 사용합니다.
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

# DB Subnet A/C가 공유하며 인터넷 기본 경로를 두지 않습니다.
resource "aws_route_table" "db" {
  vpc_id = data.terraform_remote_state.common.outputs.vpc_id

  tags = {
    Name = "${local.name_prefix}-db-rt"
  }
}

resource "aws_route_table_association" "db_private_a" {
  subnet_id      = aws_subnet.db_private_a.id
  route_table_id = aws_route_table.db.id
}

resource "aws_route_table_association" "db_private_c" {
  subnet_id      = aws_subnet.db_private_c.id
  route_table_id = aws_route_table.db.id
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

# PROD k3s Node에서만 MySQL 연결을 허용합니다.
# 별도 egress 규칙을 선언하지 않아 DB의 신규 외부 연결을 허용하지 않습니다.
resource "aws_security_group" "rds" {
  name        = "${local.name_prefix}-rds-sg"
  description = "Allow MySQL access from PROD k3s nodes only"
  vpc_id      = data.terraform_remote_state.common.outputs.vpc_id

  ingress {
    description     = "MySQL from PROD k3s nodes"
    from_port       = 3306
    to_port         = 3306
    protocol        = "tcp"
    security_groups = [aws_security_group.k3s.id]
  }

  tags = {
    Name = "${local.name_prefix}-rds-sg"
  }
}
