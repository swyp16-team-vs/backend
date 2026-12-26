# 기존 OIDC Provider 참조
data "aws_iam_openid_connect_provider" "github" {
  count = var.use_existing_github_oidc_provider ? 1 : 0

  url = "https://token.actions.githubusercontent.com"
}

# 신규 OIDC Provider 생성 시 인증서 조회
data "tls_certificate" "github" {
  count = var.use_existing_github_oidc_provider ? 0 : 1

  url = "https://token.actions.githubusercontent.com"
}

# 신규 OIDC Provider 생성
resource "aws_iam_openid_connect_provider" "github" {
  count = var.use_existing_github_oidc_provider ? 0 : 1

  url             = "https://token.actions.githubusercontent.com"
  client_id_list  = ["sts.amazonaws.com"]
  thumbprint_list = [data.tls_certificate.github[0].certificates[0].sha1_fingerprint]

  tags = {
    Name      = "github-actions-oidc"
    ManagedBy = "opentofu"
  }
}

# 기존 또는 신규 OIDC Provider ARN 참조
locals {
  github_oidc_provider_arn = (
    var.use_existing_github_oidc_provider
    ? data.aws_iam_openid_connect_provider.github[0].arn
    : aws_iam_openid_connect_provider.github[0].arn
  )
}