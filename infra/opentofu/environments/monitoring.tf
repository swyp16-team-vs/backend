# EC2 호스트 메트릭 수집, CloudWatch Agent 배포와 PROD 인스턴스 알람을 구성합니다.

locals {
  cloudwatch_agent_parameter_name = "AmazonCloudWatch-${var.project_name}-${local.environment}-host-metrics"

  # InstanceId 집계만 남겨 각 인스턴스에서 메모리·루트 디스크 메트릭 한 쌍만 전송합니다.
  cloudwatch_agent_metrics_config = {
    agent = {
      metrics_collection_interval = 60
      run_as_user                 = "root"
    }
    metrics = {
      namespace              = "CWAgent"
      append_dimensions      = { InstanceId = "$${aws:InstanceId}" }
      aggregation_dimensions = [["InstanceId"]]
      metrics_collected = {
        mem = {
          measurement                 = ["mem_used_percent"]
          metrics_collection_interval = 60
          drop_original_metrics       = ["mem_used_percent"]
        }
        disk = {
          resources                   = ["/"]
          measurement                 = ["used_percent"]
          metrics_collection_interval = 60
          drop_device                 = true
          drop_original_metrics       = ["disk_used_percent"]
        }
      }
    }
  }

  host_instances = {
    nat = { id = aws_instance.nat.id, role = aws_iam_role.nat.id }
    k3s = { id = aws_instance.k3s.id, role = aws_iam_role.k3s.id }
  }

  host_alarm_definitions = {
    k3s_cpu = {
      instance_id = aws_instance.k3s.id
      metric_name = "CPUUtilization"
      namespace   = "AWS/EC2"
      statistic   = "Average"
      period      = 300
      threshold   = 80
      comparison  = "GreaterThanOrEqualToThreshold"
      evaluations = 2
      unit        = "Percent"
      missing     = "missing"
      summary     = "k3s EC2 CPU utilization >= 80% for 10 minutes"
    }
    k3s_status_check = {
      instance_id = aws_instance.k3s.id
      metric_name = "StatusCheckFailed"
      namespace   = "AWS/EC2"
      statistic   = "Maximum"
      period      = 60
      threshold   = 1
      comparison  = "GreaterThanOrEqualToThreshold"
      evaluations = 2
      unit        = "Count"
      missing     = "missing"
      summary     = "k3s EC2 status check failed"
    }
    k3s_cpu_credit = {
      instance_id = aws_instance.k3s.id
      metric_name = "CPUCreditBalance"
      namespace   = "AWS/EC2"
      statistic   = "Minimum"
      period      = 300
      threshold   = 20
      comparison  = "LessThanOrEqualToThreshold"
      evaluations = 2
      unit        = "Count"
      missing     = "missing"
      summary     = "k3s EC2 CPU credit balance <= 20 for 10 minutes"
    }
    k3s_memory = {
      instance_id = aws_instance.k3s.id
      metric_name = "mem_used_percent"
      namespace   = "CWAgent"
      statistic   = "Average"
      period      = 60
      threshold   = 80
      comparison  = "GreaterThanOrEqualToThreshold"
      evaluations = 10
      unit        = "Percent"
      missing     = "breaching"
      summary     = "k3s memory usage >= 80% or agent data missing for 10 minutes"
    }
    k3s_disk = {
      instance_id = aws_instance.k3s.id
      metric_name = "disk_used_percent"
      namespace   = "CWAgent"
      statistic   = "Average"
      period      = 60
      threshold   = 80
      comparison  = "GreaterThanOrEqualToThreshold"
      evaluations = 10
      unit        = "Percent"
      missing     = "breaching"
      summary     = "k3s root filesystem usage >= 80% or agent data missing for 10 minutes"
    }
    nat_cpu = {
      instance_id = aws_instance.nat.id
      metric_name = "CPUUtilization"
      namespace   = "AWS/EC2"
      statistic   = "Average"
      period      = 300
      threshold   = 80
      comparison  = "GreaterThanOrEqualToThreshold"
      evaluations = 2
      unit        = "Percent"
      missing     = "missing"
      summary     = "NAT EC2 CPU utilization >= 80% for 10 minutes"
    }
    nat_status_check = {
      instance_id = aws_instance.nat.id
      metric_name = "StatusCheckFailed"
      namespace   = "AWS/EC2"
      statistic   = "Maximum"
      period      = 60
      threshold   = 1
      comparison  = "GreaterThanOrEqualToThreshold"
      evaluations = 2
      unit        = "Count"
      missing     = "missing"
      summary     = "NAT EC2 status check failed"
    }
    nat_memory = {
      instance_id = aws_instance.nat.id
      metric_name = "mem_used_percent"
      namespace   = "CWAgent"
      statistic   = "Average"
      period      = 60
      threshold   = 80
      comparison  = "GreaterThanOrEqualToThreshold"
      evaluations = 10
      unit        = "Percent"
      missing     = "breaching"
      summary     = "NAT memory usage >= 80% or agent data missing for 10 minutes"
    }
    nat_disk = {
      instance_id = aws_instance.nat.id
      metric_name = "disk_used_percent"
      namespace   = "CWAgent"
      statistic   = "Average"
      period      = 60
      threshold   = 80
      comparison  = "GreaterThanOrEqualToThreshold"
      evaluations = 10
      unit        = "Percent"
      missing     = "breaching"
      summary     = "NAT root filesystem usage >= 80% or agent data missing for 10 minutes"
    }
  }

  rds_alarm_definitions = {
    cpu = {
      metric_name = "CPUUtilization"
      threshold   = 80
      comparison  = "GreaterThanOrEqualToThreshold"
      unit        = "Percent"
      summary     = "RDS CPU utilization >= 80%"
    }
    freeable_memory = {
      metric_name = "FreeableMemory"
      threshold   = 104857600
      comparison  = "LessThanOrEqualToThreshold"
      unit        = "Bytes"
      summary     = "RDS freeable memory <= 100 MiB"
    }
    free_storage_space = {
      metric_name = "FreeStorageSpace"
      threshold   = 2147483648
      comparison  = "LessThanOrEqualToThreshold"
      unit        = "Bytes"
      summary     = "RDS free storage space <= 2 GiB"
    }
    cpu_credit_balance = {
      metric_name = "CPUCreditBalance"
      threshold   = 10
      comparison  = "LessThanOrEqualToThreshold"
      unit        = "Count"
      summary     = "RDS CPU credit balance <= 10"
    }
  }
}

# SecureString이 아닌 운영 설정만 Parameter Store에 둡니다.
resource "aws_ssm_parameter" "cloudwatch_agent_metrics" {
  name        = local.cloudwatch_agent_parameter_name
  description = "EC2 memory and root filesystem metrics configuration"
  type        = "String"
  value       = jsonencode(local.cloudwatch_agent_metrics_config)

  tags = {
    Name = local.cloudwatch_agent_parameter_name
  }
}

# SSM Run Command로 최신 Agent를 설치하고 Parameter Store 설정으로 기동합니다.
resource "aws_ssm_document" "cloudwatch_agent_install" {
  name            = "${local.name_prefix}-install-cloudwatch-agent"
  document_type   = "Command"
  document_format = "JSON"

  content = jsonencode({
    schemaVersion = "2.2"
    description   = "Install and configure the latest CloudWatch Agent on PROD EC2 instances"
    mainSteps = [
      {
        action = "aws:configurePackage"
        name   = "installCloudWatchAgent"
        inputs = {
          name    = "AmazonCloudWatchAgent"
          action  = "Install"
          version = "latest"
        }
      },
      {
        action = "aws:runShellScript"
        name   = "configureAndStartCloudWatchAgent"
        inputs = {
          runCommand = [
            "/opt/aws/amazon-cloudwatch-agent/bin/amazon-cloudwatch-agent-ctl -a fetch-config -m ec2 -c ssm:${local.cloudwatch_agent_parameter_name} -s"
          ]
        }
      }
    ]
  })

  tags = {
    Name = "${local.name_prefix}-install-cloudwatch-agent"
  }
}

# 기존 NAT 및 k3s EC2만 대상으로 하며 EC2 자체는 변경·재생성하지 않습니다.
resource "aws_ssm_association" "cloudwatch_agent_install" {
  name             = aws_ssm_document.cloudwatch_agent_install.name
  document_version = "$LATEST"
  association_name = "${local.name_prefix}-cloudwatch-agent"

  targets {
    key    = "InstanceIds"
    values = [aws_instance.nat.id, aws_instance.k3s.id]
  }

  max_concurrency = "1"
  max_errors      = "0"

  depends_on = [
    aws_ssm_parameter.cloudwatch_agent_metrics,
    aws_iam_role_policy.cloudwatch_agent_metrics,
  ]
  # CloudWatch Agent 설정값 변경 시 Association을 재생성하여
  # EC2에 변경된 설정을 다시 적용
  lifecycle {
    replace_triggered_by = [
      aws_ssm_parameter.cloudwatch_agent_metrics.value
    ]
  }
}

# CloudWatch Agent가 CWAgent 네임스페이스만 기록하고 지정된 설정값만 읽도록 제한합니다.
data "aws_iam_policy_document" "cloudwatch_agent_metrics" {
  statement {
    sid       = "PublishHostMetrics"
    effect    = "Allow"
    actions   = ["cloudwatch:PutMetricData"]
    resources = ["*"]

    condition {
      test     = "StringEquals"
      variable = "cloudwatch:namespace"
      values   = ["CWAgent"]
    }
  }

  statement {
    sid    = "ReadAgentConfiguration"
    effect = "Allow"
    actions = [
      "ssm:GetParameter",
      "ssm:GetParameters",
    ]
    resources = [aws_ssm_parameter.cloudwatch_agent_metrics.arn]
  }

  # EC2 메타데이터 조회 권한
  statement {
    sid    = "ReadEC2Metadata"
    effect = "Allow"

    actions = [
      "ec2:DescribeTags",
      "ec2:DescribeVolumes",
    ]

    resources = ["*"]

    condition {
      test     = "StringEquals"
      variable = "aws:RequestedRegion"
      values   = [var.aws_region]
    }
  }
}

resource "aws_iam_role_policy" "cloudwatch_agent_metrics" {
  for_each = local.host_instances

  name   = "${local.name_prefix}-cloudwatch-agent-metrics"
  role   = each.value.role
  policy = data.aws_iam_policy_document.cloudwatch_agent_metrics.json
}

# 9개 표준 해상도 단일 메트릭 Alarm을 Common SNS Topic으로 알립니다.
resource "aws_cloudwatch_metric_alarm" "host" {
  for_each = var.enable_cloudwatch_alarms ? local.host_alarm_definitions : {}

  alarm_name          = "${local.name_prefix}-${each.key}"
  alarm_description   = each.value.summary
  namespace           = each.value.namespace
  metric_name         = each.value.metric_name
  statistic           = each.value.statistic
  period              = each.value.period
  evaluation_periods  = each.value.evaluations
  datapoints_to_alarm = each.value.evaluations
  threshold           = each.value.threshold
  comparison_operator = each.value.comparison
  treat_missing_data  = each.value.missing
  unit                = each.value.unit
  actions_enabled     = true
  alarm_actions       = [data.terraform_remote_state.common.outputs.infra_alerts_topic_arn]
  ok_actions          = [data.terraform_remote_state.common.outputs.infra_alerts_topic_arn]

  dimensions = {
    InstanceId = each.value.instance_id
  }

  tags = {
    Name = "${local.name_prefix}-${each.key}"
  }
}

resource "aws_cloudwatch_metric_alarm" "rds" {
  for_each = var.enable_cloudwatch_alarms ? local.rds_alarm_definitions : {}

  alarm_name          = "${local.name_prefix}-rds-${each.key}"
  alarm_description   = each.value.summary
  namespace           = "AWS/RDS"
  metric_name         = each.value.metric_name
  statistic           = "Average"
  period              = 300
  evaluation_periods  = 1
  datapoints_to_alarm = 1
  threshold           = each.value.threshold
  comparison_operator = each.value.comparison
  treat_missing_data  = "missing"
  unit                = each.value.unit
  actions_enabled     = true
  alarm_actions       = [data.terraform_remote_state.common.outputs.infra_alerts_topic_arn]
  ok_actions          = [data.terraform_remote_state.common.outputs.infra_alerts_topic_arn]

  dimensions = {
    DBInstanceIdentifier = var.rds_identifier
  }

  tags = {
    Name = "${local.name_prefix}-rds-${each.key}"
  }
}
