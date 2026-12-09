# Common Root Module의 공용 VPC와 IGW 출력을 읽기 전용으로 참조합니다.
data "terraform_remote_state" "common" {
  backend = "local"
  config = {
    path = "${path.module}/../common/terraform.tfstate"
  }
}

resource "terraform_data" "dev_workspace_guard" {
  input = terraform.workspace

  lifecycle {
    precondition {
      condition     = terraform.workspace == "dev" && local.environment == "dev"
      error_message = "This Root Module is restricted to the dev Workspace."
    }
  }
}
