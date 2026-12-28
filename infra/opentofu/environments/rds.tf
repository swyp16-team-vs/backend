resource "aws_db_subnet_group" "mysql" {
  name = "${local.name_prefix}-rds-subnet-group"
  subnet_ids = [
    aws_subnet.db_private_a.id,
    aws_subnet.db_private_c.id,
  ]
  description = "Private subnets for the PROD MySQL RDS instance"

  tags = {
    Name = "${local.name_prefix}-rds-subnet-group"
  }
}

resource "aws_db_instance" "mysql" {
  identifier                  = var.rds_identifier
  engine                      = "mysql"
  engine_version              = var.rds_engine_version
  instance_class              = var.rds_instance_class
  availability_zone           = var.db_subnet_c_availability_zone
  db_name                     = var.rds_db_name
  username                    = var.rds_master_username
  manage_master_user_password = true
  port                        = 3306

  allocated_storage     = var.rds_allocated_storage
  max_allocated_storage = var.rds_max_allocated_storage
  storage_type          = "gp3"
  storage_encrypted     = true

  multi_az               = false
  publicly_accessible    = false
  db_subnet_group_name   = aws_db_subnet_group.mysql.name
  vpc_security_group_ids = [aws_security_group.rds.id]

  auto_minor_version_upgrade = false
  backup_retention_period    = var.rds_backup_retention_period
 
  # 운영 적용 할때
  # 운영 중 실수로 인한 삭제 방지
  deletion_protection = true
  # 삭제 시 최종 스냅샷 생성 - 수동으로 삭제 필수
  skip_final_snapshot = false
  # 최종 스냅샷 이름 지정
  final_snapshot_identifier = "mysql-final"


  enabled_cloudwatch_logs_exports = ["error"]

  depends_on = [aws_cloudwatch_log_group.rds_error]

  tags = {
    Name = var.rds_identifier
  }
}
